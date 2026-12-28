package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.ApprovalView;
import io.github.ahrimjang.mail.common.CampaignView;
import io.github.ahrimjang.mail.common.CreateCampaignRequest;
import io.github.ahrimjang.mail.core.domain.ContactList;
import io.github.ahrimjang.mail.core.domain.EmailDraft;
import io.github.ahrimjang.mail.core.port.ApprovalRepository;
import io.github.ahrimjang.mail.core.port.ContactListRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalServiceTest {

    private static final long WS = 7L;

    @Mock private ApprovalRepository approvals;
    @Mock private CampaignService campaigns;
    @Mock private EmailDraftService emails;
    @Mock private ContactListRepository lists;
    @Mock private WorkspaceRepository workspaces;
    @Mock private NotificationService notifications;
    @Mock private MailSender sender;
    @Mock private WorkspaceContext ctx;

    private ApprovalService service;

    @BeforeEach
    void setUp() {
        service = new ApprovalService(approvals, campaigns, emails, lists, workspaces, notifications, sender, ctx,
                "https://console.example");
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
    }

    private ApprovalView view(boolean expired) {
        return new ApprovalView(1L, 34L, "12월 업데이트", "제목", 5L, "소식", 120, "API", "에이전트",
                Instant.now(), Instant.now().plusSeconds(3600), expired);
    }

    private void emailAndList(long listWorkspace) {
        EmailDraft email = mock(EmailDraft.class);
        lenient().when(email.getId()).thenReturn(12L);
        lenient().when(email.getName()).thenReturn("12월 업데이트");
        lenient().when(email.getSubject()).thenReturn("제목");
        lenient().when(email.getHtmlBody()).thenReturn("<p>본문</p>");
        when(emails.ownedOrThrow(12L)).thenReturn(email);
        ContactList list = mock(ContactList.class);
        lenient().when(list.getId()).thenReturn(5L);
        when(list.getWorkspaceId()).thenReturn(listWorkspace);
        when(lists.findById(5L)).thenReturn(Optional.of(list));
    }

    @Test
    void submitting_makesADraft_neverACampaign_andPutsItInTheInbox() {
        emailAndList(WS);
        when(approvals.findOpen(eq(WS), any())).thenReturn(List.of());
        CampaignView draft = mock(CampaignView.class);
        when(draft.id()).thenReturn(34L);
        when(campaigns.saveDraft(any())).thenReturn(draft);
        when(approvals.insert(eq(WS), eq(34L), eq(3L), eq("API"), eq("에이전트"), any())).thenReturn(1L);
        when(approvals.findOpenById(eq(WS), eq(1L), any())).thenReturn(Optional.of(view(false)));
        when(approvals.notifyEmailEnabled(WS)).thenReturn(false);

        service.submit(12L, 5L, null, "API", 3L, "에이전트");

        ArgumentCaptor<CreateCampaignRequest> request = ArgumentCaptor.forClass(CreateCampaignRequest.class);
        verify(campaigns).saveDraft(request.capture());
        assertThat(request.getValue().listId()).isEqualTo(5L);
        assertThat(request.getValue().body()).isEqualTo("<p>본문</p>");
        verify(campaigns, never()).create(any());   // 발송 등록은 사람이 콘솔에서 한다
        verify(notifications).billingEvent(eq(WS), eq("APPROVAL_REQUESTED"), any());
    }

    @Test
    void anotherWorkspacesList_looksLikeNotFound() {
        emailAndList(99L);

        assertThatThrownBy(() -> service.submit(12L, 5L, null, "API", 3L, "에이전트"))
                .isInstanceOf(NoSuchElementException.class);
        verify(campaigns, never()).saveDraft(any());
    }

    @Test
    void tooManyOpenDrafts_areRefused() {
        emailAndList(WS);
        when(approvals.findOpen(eq(WS), any())).thenReturn(Collections.nCopies(ApprovalService.MAX_OPEN, view(false)));

        assertThatThrownBy(() -> service.submit(12L, 5L, null, "API", 3L, "에이전트"))
                .isInstanceOf(IllegalStateException.class);
        verify(campaigns, never()).saveDraft(any());
    }

    @Test
    void discarding_deletesTheCampaignDraft_onlyForTheWinnerOfTheClaim() {
        when(approvals.findOpenById(eq(WS), eq(1L), any())).thenReturn(Optional.of(view(false)));
        when(approvals.markDiscarded(eq(WS), eq(1L), any())).thenReturn(true);

        service.discard(1L);

        verify(campaigns).deleteDraft(34L);
    }

    @Test
    void discardingSomeoneElsesApproval_looksLikeNotFound() {
        when(approvals.findOpenById(eq(WS), anyLong(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.discard(9L)).isInstanceOf(NoSuchElementException.class);
        verify(campaigns, never()).deleteDraft(any());
    }

    @Test
    void theSourceLabel_followsTheWording() {
        assertThat(ApprovalService.sourceLabel(view(false))).isEqualTo("API 키 \"에이전트\"");
    }
}
