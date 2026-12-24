package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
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

    private WorkspaceClosureService service;

    @BeforeEach
    void setUp() {
        service = new WorkspaceClosureService(closures, workspaces, users, ctx, 7, "dry-run");
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        lenient().when(ctx.currentUserEmail()).thenReturn(ADMIN);
        lenient().when(ctx.isAdmin()).thenReturn(true);
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(Workspace.of("우리 동호회")));
    }

    private Closure closure(Instant purgeAfter) {
        return new Closure(WS, ADMIN, purgeAfter.minus(Duration.ofDays(7)), purgeAfter, null);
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
    void theReport_listsDueWorkspaces_andNeverDeletes_evenInDeleteMode() {
        service = new WorkspaceClosureService(closures, workspaces, users, ctx, 7, "delete");
        when(closures.findDue(any(), anyInt())).thenReturn(List.of(closure(Instant.now().minusSeconds(60))));
        when(closures.footprint(WS)).thenReturn(new Footprint("우리 동호회", "PRO", 2, 300, 4, 900, 1, true));

        assertThat(service.reportDue()).isEqualTo(1);
        // 저장소에는 지우는 메서드가 없다 — 조회 둘만 불린다
        verify(closures).findDue(any(), anyInt());
        verify(closures).footprint(WS);
    }

    @Test
    void whenTurnedOff_theReportDoesNothing() {
        service = new WorkspaceClosureService(closures, workspaces, users, ctx, 7, "off");

        assertThat(service.reportDue()).isZero();
        verify(closures, never()).findDue(any(), anyInt());
    }
}
