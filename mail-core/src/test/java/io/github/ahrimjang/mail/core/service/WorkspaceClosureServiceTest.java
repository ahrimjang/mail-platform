package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.Subscription;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceClosureRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceClosureRepository.Closure;
import io.github.ahrimjang.mail.core.port.WorkspaceClosureRepository.Footprint;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceClosureServiceTest {

    private static final long WS = 7L;
    private static final String ADMIN = "admin@example.com";

    @Mock private WorkspaceClosureRepository closures;
    @Mock private WorkspaceRepository workspaces;
    @Mock private UserRepository users;
    @Mock private WorkspaceContext ctx;
    @Mock private CampaignRepository campaigns;
    @Mock private MailMessageRepository messages;
    @Mock private SubscriptionRepository subscriptions;
    @Mock private MailSender sender;

    private WorkspaceClosureService service;

    private WorkspaceClosureService service(String purgeMode) {
        return new WorkspaceClosureService(closures, workspaces, users, campaigns, messages, subscriptions,
                sender, ctx, 7, purgeMode, "https://console.example");
    }

    @BeforeEach
    void setUp() {
        service = service("dry-run");
        lenient().when(subscriptions.find(WS)).thenReturn(Optional.empty());
        lenient().when(closures.find(WS)).thenReturn(Optional.empty());
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        lenient().when(ctx.currentUserEmail()).thenReturn(ADMIN);
        lenient().when(ctx.isAdmin()).thenReturn(true);
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(Workspace.of("우리 동호회")));
    }

    private Closure closure(Instant purgeAfter) {
        return new Closure(WS, ADMIN, purgeAfter.minus(Duration.ofDays(7)), purgeAfter, null);
    }

    @Test
    void whenTheFeatureIsOff_noNewRequestIsTaken() {
        service = new WorkspaceClosureService(closures, workspaces, users, campaigns, messages, subscriptions,
                sender, ctx, 7, "dry-run", "https://console.example", false);

        assertThat(service.status().available()).isFalse();
        assertThatThrownBy(() -> service.request("우리 동호회")).isInstanceOf(IllegalStateException.class);
        verify(closures, never()).request(any(), any(), any(), any());
    }

    @Test
    void aRequest_needsTheExactWorkspaceName() {
        assertThatThrownBy(() -> service.request("우리동호회"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(closures, never()).request(any(), any(), any(), any());
    }

    @Test
    void aRequest_setsTheDeadlineSevenDaysOut() {
        when(closures.request(eq(WS), eq(ADMIN), any(), any())).thenReturn(true);

        service.request(" 우리 동호회 ");

        ArgumentCaptor<Instant> now = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> deadline = ArgumentCaptor.forClass(Instant.class);
        verify(closures).request(eq(WS), eq(ADMIN), now.capture(), deadline.capture());
        assertThat(Duration.between(now.getValue(), deadline.getValue())).isEqualTo(Duration.ofDays(7));
    }

    @Test
    void whileACampaignIsSending_theRequestIsRefused() {
        when(closures.countActiveCampaigns(WS)).thenReturn(1L);

        assertThatThrownBy(() -> service.request("우리 동호회")).isInstanceOf(IllegalStateException.class);
        verify(closures, never()).request(any(), any(), any(), any());
    }

    @Test
    void aRequest_cancelsScheduledCampaigns_andTellsEveryAdmin() throws Exception {
        when(closures.request(eq(WS), eq(ADMIN), any(), any())).thenReturn(true);
        when(closures.findScheduledCampaignIds(WS)).thenReturn(List.of(11L, 12L));
        when(campaigns.claimForCancel(11L)).thenReturn(true);
        when(campaigns.claimForCancel(12L)).thenReturn(false);   // 그 사이 풀려 나갔다 — 건드리지 않는다
        when(closures.findAdminEmails(WS)).thenReturn(List.of(ADMIN, "other@example.com"));

        service.request("우리 동호회");

        verify(messages).cancelPendingByCampaign(11L);
        verify(messages, never()).cancelPendingByCampaign(12L);
        verify(sender).send(eq(ADMIN), any(), any(), any(), any(), any());
        verify(sender).send(eq("other@example.com"), any(), any(), any(), any(), any());
        verify(subscriptions, never()).setPendingPlan(any(), any());
    }

    @Test
    void withASubscription_theNoRefundNoticeMustBeAcknowledged_thenCancellationIsScheduled() {
        when(subscriptions.find(WS)).thenReturn(Optional.of(org.mockito.Mockito.mock(Subscription.class)));

        assertThatThrownBy(() -> service.request("우리 동호회", null)).isInstanceOf(IllegalArgumentException.class);
        verify(closures, never()).request(any(), any(), any(), any());

        when(closures.request(eq(WS), eq(ADMIN), any(), any())).thenReturn(true);
        service.request("우리 동호회", true);
        verify(subscriptions).setPendingPlan(WS, Plan.STARTER);
    }

    @Test
    void requestingAgain_doesNothingTwice() {
        when(closures.find(WS)).thenReturn(Optional.of(closure(Instant.now().plusSeconds(3600))));

        service.request("우리 동호회");

        verify(closures, never()).request(any(), any(), any(), any());
        verify(closures, never()).findScheduledCampaignIds(any());
    }

    @Test
    void onlyAdmins_canRequestOrCancel() {
        when(ctx.isAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.request("우리 동호회")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.cancel()).isInstanceOf(ForbiddenException.class);
        verify(closures, never()).request(any(), any(), any(), any());
        verify(closures, never()).cancelIfWithinGrace(any(), any());
    }

    @Test
    void cancelling_afterTheGracePeriod_isRefused() {
        when(closures.cancelIfWithinGrace(eq(WS), any())).thenReturn(false);
        when(closures.find(WS)).thenReturn(Optional.of(closure(Instant.now().minusSeconds(60))));

        assertThatThrownBy(() -> service.cancel()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cancelling_withNothingRequested_isANoOp() {
        when(closures.cancelIfWithinGrace(eq(WS), any())).thenReturn(false);
        when(closures.find(WS)).thenReturn(Optional.empty());

        assertThat(service.cancel().requested()).isFalse();
    }

    @Test
    void whileClosing_newSendsAreRefused() {
        when(closures.find(WS)).thenReturn(Optional.of(closure(Instant.now().plusSeconds(3600))));
        assertThatThrownBy(() -> service.assertNotClosing(WS)).isInstanceOf(IllegalStateException.class);

        when(closures.find(WS)).thenReturn(Optional.empty());
        assertThatCode(() -> service.assertNotClosing(WS)).doesNotThrowAnyException();
    }

    @Test
    void login_isRefusedOnlyOnceTheGracePeriodIsOver() {
        User user = User.register(ADMIN, "hash", "관리자");
        user.setWorkspaceId(WS);
        when(users.findByEmail(ADMIN)).thenReturn(Optional.of(user));

        when(closures.find(WS)).thenReturn(Optional.of(closure(Instant.now().plusSeconds(3600))));
        assertThatCode(() -> service.assertLoginAllowed(ADMIN)).doesNotThrowAnyException();   // 유예 중에는 들어와서 취소할 수 있어야 한다

        when(closures.find(WS)).thenReturn(Optional.of(closure(Instant.now().minusSeconds(60))));
        assertThatThrownBy(() -> service.assertLoginAllowed(ADMIN)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void byDefault_theReportListsDueWorkspaces_andDeletesNothing() {
        when(closures.findDue(any(), anyInt())).thenReturn(List.of(closure(Instant.now().minusSeconds(60))));
        when(closures.footprint(WS)).thenReturn(new Footprint("우리 동호회", "PRO", 2, 300, 4, 900, 1, true));

        assertThat(service.reportDue()).isEqualTo(1);
        verify(closures, never()).purge(any(), any());
    }

    @Test
    void onlyInDeleteMode_dueWorkspacesArePurged() {
        service = service("delete");
        when(closures.findDue(any(), anyInt())).thenReturn(List.of(closure(Instant.now().minusSeconds(60))));
        when(closures.footprint(WS)).thenReturn(new Footprint("우리 동호회", "PRO", 2, 300, 4, 900, 1, true));
        when(closures.purge(eq(WS), any())).thenReturn(
                new WorkspaceClosureRepository.PurgeResult(true, 1_234, List.of("a.png")));

        assertThat(service.reportDue()).isEqualTo(1);
        verify(closures).purge(eq(WS), any());
    }

    @Test
    void aFailedPurge_doesNotStopTheRun() {
        service = service("delete");
        when(closures.findDue(any(), anyInt())).thenReturn(List.of(closure(Instant.now().minusSeconds(60))));
        when(closures.footprint(WS)).thenReturn(new Footprint("우리 동호회", "PRO", 2, 300, 4, 900, 1, true));
        when(closures.purge(eq(WS), any())).thenThrow(new IllegalStateException("db"));

        assertThatCode(() -> service.reportDue()).doesNotThrowAnyException();
    }

    @Test
    void whenTurnedOff_theReportDoesNothing() {
        service = service("off");

        assertThat(service.reportDue()).isZero();
        verify(closures, never()).findDue(any(), anyInt());
    }
}
