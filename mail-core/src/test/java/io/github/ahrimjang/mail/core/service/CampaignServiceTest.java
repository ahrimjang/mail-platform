package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.CampaignStatus;
import io.github.ahrimjang.mail.common.CampaignView;
import io.github.ahrimjang.mail.common.CreateCampaignRequest;
import io.github.ahrimjang.mail.common.EventType;
import io.github.ahrimjang.mail.common.MessageStatus;
import io.github.ahrimjang.mail.core.domain.Campaign;
import io.github.ahrimjang.mail.core.domain.MailMessage;
import io.github.ahrimjang.mail.core.domain.Template;
import io.github.ahrimjang.mail.core.domain.ContactList;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.ContactListRepository;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.EmailEventRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository.MessageCounts;
import io.github.ahrimjang.mail.core.port.MailQueue;
import io.github.ahrimjang.mail.core.port.TemplateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CampaignServiceTest {

    /** The acting tenant every scoped call resolves to in these tests. */
    private static final long WS = 7L;

    @Mock
    private WorkspaceContext ctx;

    @BeforeEach
    void stubWorkspaceContext() {
        org.mockito.Mockito.lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        org.mockito.Mockito.lenient().when(ctx.currentUserEmail()).thenReturn("actor@ws.com");
    }

    private static final long CAMPAIGN_ID = 42L;

    @Mock
    private CampaignRepository campaigns;
    @Mock
    private MailMessageRepository messages;
    @Mock
    private EmailEventRepository events;
    @Mock
    private MailQueue mailQueue;
    @Mock
    private TemplateRepository templates;
    @Mock
    private ContactRepository contacts;
    @Mock
    private ContactListRepository lists;
    @Mock
    private PlanLimits planLimits;   // mock 기본은 no-op = 한도 여유 상태
    @Mock
    private EmailVerificationService verification;   // mock 기본은 no-op = 인증 완료 상태
    @Mock
    private EmailDraftService emailDrafts;
    @Mock
    private SendingSuspensionService suspensionGuard;   // mock 기본 no-op = 정지 아님
    @Mock
    private SenderPolicy senderPolicy;   // mock 기본 no-op = 발신 제한 없음
    @Mock
    private SendingWarmupService warmup;   // mock 기본 no-op = 워밍업 통과

    @Mock
    private PlatformSendCapService platformCap;
    @Mock
    private AdvertisingService advertising;   // mock 기본 = 광고 아님
    @InjectMocks
    private CampaignService service;

    @org.junit.jupiter.api.Test
    void create_snapshotsTheSelectedEmailContent() {
        io.github.ahrimjang.mail.core.domain.EmailDraft email =
                io.github.ahrimjang.mail.core.domain.EmailDraft.of(WS, "7월 뉴스레터", "이메일 제목", "<p>이메일 본문</p>", null);
        when(emailDrafts.ownedOrThrow(55L)).thenReturn(email);
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();

        service.create(new CreateCampaignRequest(
                null, null, java.util.List.of("a@x.com"), null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                55L, null, null));

        org.mockito.ArgumentCaptor<Campaign> saved = org.mockito.ArgumentCaptor.forClass(Campaign.class);
        org.mockito.Mockito.verify(campaigns).save(saved.capture());
        org.assertj.core.api.Assertions.assertThat(saved.getValue().getSubject()).isEqualTo("이메일 제목");
        org.assertj.core.api.Assertions.assertThat(saved.getValue().getBody()).isEqualTo("<p>이메일 본문</p>");
    }

    @org.junit.jupiter.api.Test
    void create_isBlockedWhenTheMonthlySendLimitIsReached() {
        org.mockito.Mockito.doThrow(new PlanLimitExceededException("이번 달 발송 한도(1,000통)에 도달했습니다."))
                .when(planLimits).assertCampaignRegistrationAllowed(org.mockito.ArgumentMatchers.eq(WS), org.mockito.ArgumentMatchers.anyLong());

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        service.create(new CreateCampaignRequest(
                                "s", "<p>b</p>", java.util.List.of("a@x.com"), null, null, null, null,
                                null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(PlanLimitExceededException.class);
        org.mockito.Mockito.verify(campaigns, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(mailQueue, org.mockito.Mockito.never()).enqueue(org.mockito.ArgumentMatchers.anyLong());
    }

    private void stubCampaignSaveAssigningId() {
        when(campaigns.save(any(Campaign.class))).thenAnswer(inv -> {
            Campaign c = inv.getArgument(0);
            c.setId(CAMPAIGN_ID);
            return c;
        });
    }

    /** saveAll echoes its argument with ids 100, 101, ... assigned, like the real adapter. */
    private void stubMessageSaveAllAssigningIds() {
        when(messages.saveAll(anyList())).thenAnswer(inv -> {
            List<MailMessage> queued = inv.getArgument(0);
            long id = 100;
            for (MailMessage m : queued) {
                m.setId(id++);
            }
            return queued;
        });
    }

    /** 진행 중 캠페인 한 건의 뷰 집계 — GROUP BY 1회. 오픈·클릭 카운터는 mock 기본값(없음 = 0). */
    private void stubViewCounts(long total, long pending) {
        when(messages.countByCampaigns(List.of(CAMPAIGN_ID)))
                .thenReturn(java.util.Map.of(CAMPAIGN_ID, new MessageCounts(total, pending, 0, 0, 0, 0, 0)));
    }

    @SuppressWarnings("unchecked")
    private List<MailMessage> capturedSavedMessages() {
        ArgumentCaptor<List<MailMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(messages).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    void create_direct_savesQueuedCampaignAndOnePendingMessagePerRecipient() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(2, 2);

        CampaignView view = service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi there</p>", List.of("a@example.com", "b@example.com"), null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> campaignCaptor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(campaignCaptor.capture());
        assertThat(campaignCaptor.getValue().getStatus()).isEqualTo(CampaignStatus.QUEUED);
        assertThat(campaignCaptor.getValue().getCreatedBy()).isEqualTo("actor@ws.com");
        assertThat(campaignCaptor.getValue().getSubject()).isEqualTo("Hello");
        assertThat(campaignCaptor.getValue().getBody()).isEqualTo("<p>Hi there</p>");

        List<MailMessage> queued = capturedSavedMessages();
        assertThat(queued).hasSize(2);
        assertThat(queued).extracting(MailMessage::getRecipient)
                .containsExactly("a@example.com", "b@example.com");
        assertThat(queued).allSatisfy(m -> {
            assertThat(m.getStatus()).isEqualTo(MessageStatus.PENDING);
            assertThat(m.getCampaignId()).isEqualTo(CAMPAIGN_ID);
            assertThat(m.getUnsubToken()).isNotBlank();
            assertThat(m.getTrackingToken()).isNotBlank();
            assertThat(m.getContactId()).isNull();
        });

        assertThat(view.id()).isEqualTo(CAMPAIGN_ID);
        assertThat(view.status()).isEqualTo(CampaignStatus.QUEUED);
        assertThat(view.total()).isEqualTo(2);
        assertThat(view.pending()).isEqualTo(2);
    }

    @Test
    void create_direct_enqueuesOneJobPerSavedMessageId() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(2, 2);

        service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com", "b@example.com"), null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null));

        verify(mailQueue).enqueue(100L);
        verify(mailQueue).enqueue(101L);
        verifyNoMoreInteractions(mailQueue);
    }

    @Test
    void create_withTemplateId_snapshotsTemplateSubjectAndBody() {
        Template template = Template.create("welcome", "Welcome {{firstName}}", "<p>Hi {{firstName}}</p>");
        when(templates.findById(7L)).thenReturn(Optional.of(template));
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(1, 1);

        // Direct subject/body must be ignored when templateId is present.
        service.create(new CreateCampaignRequest(
                "ignored subject", "ignored body", List.of("a@example.com"), 7L, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getSubject()).isEqualTo("Welcome {{firstName}}");
        assertThat(captor.getValue().getBody()).isEqualTo("<p>Hi {{firstName}}</p>");
    }

    @Test
    void create_withUnknownTemplateId_throwsNoSuchElement() {
        when(templates.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                null, null, List.of("a@example.com"), 99L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("99");

        verifyNoInteractions(campaigns, messages, mailQueue);
    }


    /** The campaign's target list, owned by the acting tenant. */
    private void stubOwnedList(long listId) {
        ContactList list = ContactList.of("타깃", null);
        list.setId(listId);
        list.setWorkspaceId(WS);
        org.mockito.Mockito.lenient().when(lists.findById(listId)).thenReturn(Optional.of(list));
    }

    @Test
    void create_withListId_defersRecipientExpansionToAFanoutJob() {
        // List campaigns are O(1) at create time: no members are loaded and no
        // messages are saved — the worker expands them off a single fan-out job.
        stubOwnedList(5L);
        when(contacts.countByListId(5L)).thenReturn(2L);
        stubCampaignSaveAssigningId();
        stubViewCounts(0, 0);

        service.create(new CreateCampaignRequest(
                "Subject", "<p>Body</p>", null, null, 5L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null));

        verify(mailQueue).enqueueFanout(CAMPAIGN_ID);
        verifyNoMoreInteractions(mailQueue);
        verify(messages, never()).saveAll(anyList());
    }

    @Test
    void create_withEmptyList_throwsIllegalArgument() {
        stubOwnedList(5L);
        when(contacts.countByListId(5L)).thenReturn(0L);

        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Subject", "<p>Body</p>", null, null, 5L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("5");

        // 검증이 저장보다 앞 — 실패한 등록이 잡 없는 QUEUED 행(고아)을 남기지 않는다(ARCH-5)
        verify(campaigns, never()).save(any());
        verify(messages, never()).saveAll(anyList());
        verifyNoInteractions(mailQueue);
    }

    @Test
    void create_withBlankSubjectOrBodyAndNoTemplate_throwsIllegalArgument() {
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "  ", "<p>Body</p>", List.of("a@example.com"), null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Subject", null, List.of("a@example.com"), null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        // Validation happens before any persistence or queueing.
        verifyNoInteractions(campaigns, messages, mailQueue);
    }

    @Test
    void recentMessages_mapsRowsAndCapsLimit() {
        Campaign existing = Campaign.draft("Hello", "<p>Hi</p>");
        existing.setWorkspaceId(WS);
        existing.setId(CAMPAIGN_ID);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(existing));
        MailMessage m = MailMessage.queued(CAMPAIGN_ID, "a@example.com");
        m.setId(100L);
        m.markSent();
        when(messages.findRecentByCampaign(CAMPAIGN_ID, 200)).thenReturn(List.of(m));

        // limit above the cap is clamped to 200 before hitting the port
        var log = service.recentMessages(CAMPAIGN_ID, 5000);

        assertThat(log).hasSize(1);
        assertThat(log.get(0).id()).isEqualTo(100L);
        assertThat(log.get(0).recipient()).isEqualTo("a@example.com");
        assertThat(log.get(0).status()).isEqualTo(MessageStatus.SENT);
        assertThat(log.get(0).updatedAt()).isNotNull();
    }

    @Test
    void sendLog_mapsBucketsAndClampsParams() {
        Campaign existing = Campaign.draft("Hello", "<p>Hi</p>");
        existing.setWorkspaceId(WS);
        existing.setId(CAMPAIGN_ID);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(existing));
        Instant bucket = Instant.parse("2026-07-07T12:00:00Z");
        when(messages.aggregateLogByCampaign(CAMPAIGN_ID, 3600, 200)).thenReturn(List.of(
                new MailMessageRepository.SendLogBucket(bucket, MessageStatus.SENT, 480, null),
                new MailMessageRepository.SendLogBucket(bucket, MessageStatus.BOUNCED, 3, "mailbox full")));

        // bucketSeconds above 3600 and limit above 200 are clamped before the port call
        var log = service.sendLog(CAMPAIGN_ID, 99999, 5000);

        assertThat(log).hasSize(2);
        assertThat(log.get(0).time()).isEqualTo(bucket);
        assertThat(log.get(0).status()).isEqualTo(MessageStatus.SENT);
        assertThat(log.get(0).count()).isEqualTo(480);
        assertThat(log.get(0).detail()).isNull();
        assertThat(log.get(1).count()).isEqualTo(3);
        assertThat(log.get(1).detail()).isEqualTo("mailbox full");
    }

    @Test
    void sendLog_unknownCampaign_throwsNoSuchElement() {
        when(campaigns.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.sendLog(999L, 10, 50))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("999");
        verifyNoInteractions(messages);
    }

    @Test
    void recentMessages_unknownCampaign_throwsNoSuchElement() {
        when(campaigns.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.recentMessages(999L, 50))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("999");
        verifyNoInteractions(messages);
    }

    @Test
    void create_withSenderFields_storesThemOnTheCampaignAndView() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(1, 1);

        CampaignView view = service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null,
                "Acme 팀", "hello@acme.io", null, null, null, null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getSenderName()).isEqualTo("Acme 팀");
        assertThat(captor.getValue().getSenderEmail()).isEqualTo("hello@acme.io");
        assertThat(view.senderName()).isEqualTo("Acme 팀");
        assertThat(view.senderEmail()).isEqualTo("hello@acme.io");
    }

    @Test
    void create_withFutureScheduledAt_persistsMessagesButDefersEnqueue() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(2, 2);
        Instant later = Instant.now().plus(1, ChronoUnit.HOURS);

        CampaignView view = service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com", "b@example.com"), null, null,
                null, null, later, null, null, null, null, null, null, null, null, null, null, null, null));

        // Messages are persisted as PENDING for the scheduler to release later...
        assertThat(capturedSavedMessages()).hasSize(2);
        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getScheduledAt()).isEqualTo(later);
        assertThat(captor.getValue().getEnqueuedAt()).isNull();
        assertThat(view.scheduledAt()).isEqualTo(later);
        // ...but nothing is published to the queue yet.
        verifyNoInteractions(mailQueue);
    }

    @Test
    void create_withPastScheduledAt_sendsImmediately() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(1, 1);

        service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null,
                null, null, Instant.now().minus(1, ChronoUnit.MINUTES), null, null, null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getEnqueuedAt()).isNotNull();
        verify(mailQueue).enqueue(100L);
    }

    @Test
    void create_recordsTemplateAndListProvenanceAndResolvesNamesInView() {
        Template template = Template.create("welcome", "Welcome", "<p>Hi</p>");
        template.setId(7L);
        when(templates.findById(7L)).thenReturn(Optional.of(template));
        ContactList list = ContactList.of("뉴스레터 구독자", null);
        list.setWorkspaceId(WS);
        list.setId(5L);
        when(lists.findById(5L)).thenReturn(Optional.of(list));
        when(contacts.countByListId(5L)).thenReturn(1L);
        stubCampaignSaveAssigningId();
        stubViewCounts(0, 0);

        CampaignView view = service.create(new CreateCampaignRequest(
                null, null, null, 7L, 5L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getTemplateId()).isEqualTo(7L);
        assertThat(captor.getValue().getListId()).isEqualTo(5L);
        assertThat(view.templateId()).isEqualTo(7L);
        assertThat(view.templateName()).isEqualTo("welcome");
        assertThat(view.listId()).isEqualTo(5L);
        assertThat(view.listName()).isEqualTo("뉴스레터 구독자");
    }

    @Test
    void view_ofDeletedTemplateSource_keepsIdButLeavesNameNull() {
        Campaign existing = Campaign.draft("Hello", "<p>Hi</p>");
        existing.setWorkspaceId(WS);
        existing.setId(CAMPAIGN_ID);
        existing.setTemplateId(7L);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(existing));
        when(templates.findById(7L)).thenReturn(Optional.empty());
        stubViewCounts(1, 0);

        CampaignView view = service.get(CAMPAIGN_ID);

        assertThat(view.templateId()).isEqualTo(7L);
        assertThat(view.templateName()).isNull();
    }

    @Test
    void cancelSchedule_winningClaim_cancelsPendingMessagesAndReturnsCanceledView() {
        Campaign scheduled = Campaign.draft("Hello", "<p>Hi</p>");
        scheduled.setWorkspaceId(WS);
        scheduled.setId(CAMPAIGN_ID);
        scheduled.setStatus(CampaignStatus.QUEUED);
        when(campaigns.findById(CAMPAIGN_ID)).thenAnswer(inv -> {
            // after the claim the reload sees the canceled row
            scheduled.setStatus(CampaignStatus.CANCELED);
            return Optional.of(scheduled);
        });
        when(campaigns.claimForCancel(CAMPAIGN_ID)).thenReturn(true);
        stubViewCounts(3, 0);

        CampaignView view = service.cancelSchedule(CAMPAIGN_ID);

        verify(messages).cancelPendingByCampaign(CAMPAIGN_ID);
        assertThat(view.status()).isEqualTo(CampaignStatus.CANCELED);
        verifyNoInteractions(mailQueue);
    }

    @Test
    void cancelSchedule_lostClaim_throwsIllegalStateWithoutTouchingMessages() {
        Campaign released = Campaign.draft("Hello", "<p>Hi</p>");
        released.setWorkspaceId(WS);
        released.setId(CAMPAIGN_ID);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(released));
        // the scheduler's claimForEnqueue got there first
        when(campaigns.claimForCancel(CAMPAIGN_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.cancelSchedule(CAMPAIGN_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(String.valueOf(CAMPAIGN_ID));

        verify(messages, never()).cancelPendingByCampaign(CAMPAIGN_ID);
    }

    @Test
    void abort_winningTransition_cancelsPendingMessages() {
        // 오발송을 알아챈 순간 남은 발송을 멈추는 유일한 수단(ARCH-8)
        Campaign sending = Campaign.draft("Hello", "<p>Hi</p>");
        sending.setWorkspaceId(WS);
        sending.setId(CAMPAIGN_ID);
        sending.setStatus(CampaignStatus.SENDING);
        when(campaigns.findById(CAMPAIGN_ID)).thenAnswer(inv -> {
            sending.setStatus(CampaignStatus.CANCELED);   // 전이 후 재조회는 취소된 행을 본다
            return Optional.of(sending);
        });
        when(campaigns.abort(CAMPAIGN_ID)).thenReturn(true);
        when(messages.cancelPendingByCampaign(CAMPAIGN_ID)).thenReturn(4_200);
        stubViewCounts(10_000, 4_200);

        CampaignView view = service.abort(CAMPAIGN_ID);

        verify(campaigns).abort(CAMPAIGN_ID);
        verify(messages).cancelPendingByCampaign(CAMPAIGN_ID);
        assertThat(view.status()).isEqualTo(CampaignStatus.CANCELED);
    }

    @Test
    void abort_alreadyFinished_throwsIllegalStateWithoutTouchingMessages() {
        Campaign done = Campaign.draft("Hello", "<p>Hi</p>");
        done.setWorkspaceId(WS);
        done.setId(CAMPAIGN_ID);
        done.setStatus(CampaignStatus.COMPLETED);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(done));
        when(campaigns.abort(CAMPAIGN_ID)).thenReturn(false);   // 조건부 UPDATE 0행

        assertThatThrownBy(() -> service.abort(CAMPAIGN_ID))
                .isInstanceOf(IllegalStateException.class);

        verify(messages, never()).cancelPendingByCampaign(anyLong());
    }

    @Test
    void cancelSchedule_unknownCampaign_throwsNoSuchElement() {
        when(campaigns.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancelSchedule(999L))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("999");
        verifyNoInteractions(messages);
    }

    @Test
    void content_returnsTheSnapshottedSubjectAndBody() {
        Campaign existing = Campaign.draft("Hello {{name}}", "<p>Hi {{name}}</p>");
        existing.setWorkspaceId(WS);
        existing.setId(CAMPAIGN_ID);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(existing));

        var content = service.content(CAMPAIGN_ID);

        assertThat(content.subject()).isEqualTo("Hello {{name}}");
        assertThat(content.htmlBody()).isEqualTo("<p>Hi {{name}}</p>");
        // content is a plain read of the snapshot — no counting queries involved
        verifyNoInteractions(messages, events);
    }

    @Test
    void content_unknownCampaign_throwsNoSuchElement() {
        when(campaigns.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.content(999L))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("999");
    }

    @Test
    void create_abTest_storesVariantFieldsAndAssignsVariantsOnAdHocMessages() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(2, 2);

        // Pick one recipient per bucket side so both variants provably appear;
        // computing the expectation via the assigner keeps the test hash-proof.
        String recipientA = firstEmailWithVariant("A", 50);
        String recipientB = firstEmailWithVariant("B", 50);

        service.create(new CreateCampaignRequest(
                "Hello", "<p>A body</p>", List.of(recipientA, recipientB), null, null, null, null, null,
                "Hello B", "<p>B body</p>", null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> campaignCaptor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(campaignCaptor.capture());
        Campaign saved = campaignCaptor.getValue();
        assertThat(saved.isAbTest()).isTrue();
        assertThat(saved.getAbSubjectB()).isEqualTo("Hello B");
        assertThat(saved.getAbBodyB()).isEqualTo("<p>B body</p>");
        assertThat(saved.getAbSplitPercent()).isEqualTo(50); // null split defaults to 50

        List<MailMessage> queued = capturedSavedMessages();
        assertThat(queued).extracting(MailMessage::getVariant).containsExactly("A", "B");
    }

    @Test
    void create_abTest_withSplitPercentOutOfRange_throwsIllegalArgument() {
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null, null, null, null,
                "Hello B", null, null, 0, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("abSplitPercent");

        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null, null, null, null,
                "Hello B", null, null, 100, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("abSplitPercent");

        verifyNoInteractions(campaigns, messages, mailQueue);
    }

    @Test
    void create_abTest_withAbTemplateId_snapshotsTemplateAsVariantB() {
        Template abTemplate = Template.create("promo-b", "B from template", "<p>B body from template</p>");
        when(templates.findById(8L)).thenReturn(Optional.of(abTemplate));
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(1, 1);

        // Direct B fields must be ignored when abTemplateId is present — the
        // A/B mirror of how templateId overrides the main subject/body.
        service.create(new CreateCampaignRequest(
                "Hello", "<p>A body</p>", List.of("a@example.com"), null, null, null, null, null,
                "ignored B subject", "ignored B body", 8L, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getAbSubjectB()).isEqualTo("B from template");
        assertThat(captor.getValue().getAbBodyB()).isEqualTo("<p>B body from template</p>");
        assertThat(captor.getValue().getAbSplitPercent()).isEqualTo(50);
    }

    @Test
    void view_ofAbCampaign_carriesPerVariantDeliveryAndEngagementStats() {
        Campaign existing = Campaign.draft("Hello", "<p>Hi</p>");
        existing.setWorkspaceId(WS);
        existing.setId(CAMPAIGN_ID);
        existing.setAbSubjectB("Hello B");
        existing.setAbSplitPercent(50);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(existing));
        stubViewCounts(10, 0);
        when(messages.countByCampaignAndVariant(CAMPAIGN_ID)).thenReturn(List.of(
                new MailMessageRepository.VariantDelivery("A", 6, 5),
                new MailMessageRepository.VariantDelivery("B", 4, 4)));
        // 카운터는 캠페인×안마다 한 줄 — 캠페인 합계는 줄을 더한 값
        when(events.engagementByCampaigns(List.of(CAMPAIGN_ID))).thenReturn(List.of(
                new EmailEventRepository.CampaignEngagement(CAMPAIGN_ID, "A", 3, 1),
                new EmailEventRepository.CampaignEngagement(CAMPAIGN_ID, "B", 2, 2)));

        CampaignView view = service.get(CAMPAIGN_ID);

        assertThat(view.variants()).containsExactly(
                new CampaignView.VariantStats("A", 6, 5, 3, 1),
                new CampaignView.VariantStats("B", 4, 4, 2, 2));
        assertThat(view.opened()).isEqualTo(5);
        assertThat(view.clicked()).isEqualTo(3);
    }

    private static Campaign campaignWithStatus(long id, CampaignStatus status, Instant completedAt) {
        Campaign c = Campaign.draft("s" + id, "<p>b</p>");
        c.setId(id);
        c.setWorkspaceId(WS);
        c.setStatus(status);
        c.setCompletedAt(completedAt);
        return c;
    }

    @Test
    void list_aggregatesEveryCampaignWithAConstantNumberOfQueries() {
        // 캠페인마다 상태 COUNT 7개 + count(distinct) 2개였다 — 이제 캠페인이 몇 개든 집계는 한 번씩
        when(campaigns.findByWorkspace(WS)).thenReturn(List.of(
                campaignWithStatus(1L, CampaignStatus.SENDING, null),
                campaignWithStatus(2L, CampaignStatus.SENDING, null),
                campaignWithStatus(3L, CampaignStatus.QUEUED, null)));
        when(messages.countByCampaigns(List.of(1L, 2L, 3L))).thenReturn(java.util.Map.of(
                1L, new MessageCounts(10, 0, 0, 10, 0, 0, 0),
                2L, new MessageCounts(5, 5, 0, 0, 0, 0, 0)));
        when(events.engagementByCampaigns(List.of(1L, 2L, 3L))).thenReturn(List.of(
                new EmailEventRepository.CampaignEngagement(1L, null, 4, 1)));

        List<CampaignView> views = service.list();

        assertThat(views).extracting(CampaignView::total).containsExactly(10L, 5L, 0L);
        assertThat(views).extracting(CampaignView::opened).containsExactly(4L, 0L, 0L);
        verify(messages, never()).countByCampaign(anyLong());
        verify(events, never()).countDistinctMessages(anyLong(), any());
        // 진행 중 캠페인은 스냅샷 대상이 아니다
        verify(messages, never()).findCountSnapshots(any());
    }

    @Test
    void view_ofSettledCampaign_readsTheValidSnapshotInsteadOfCounting() {
        Campaign done = campaignWithStatus(CAMPAIGN_ID, CampaignStatus.COMPLETED, Instant.now().minus(2, ChronoUnit.HOURS));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(done));
        when(messages.findCountSnapshots(any())).thenReturn(java.util.Map.of(CAMPAIGN_ID,
                new MailMessageRepository.CountSnapshot(3, new MessageCounts(100, 0, 0, 97, 1, 2, 0))));

        CampaignView view = service.get(CAMPAIGN_ID);

        assertThat(view.sent()).isEqualTo(97);
        assertThat(view.bounced()).isEqualTo(2);
        verify(messages, never()).countByCampaigns(any());
        verify(messages, never()).saveCountSnapshot(any(), any(), any(), any());
    }

    @Test
    void view_ofSettledCampaign_withInvalidatedSnapshot_recountsAndSavesOnlyIfVersionUnchanged() {
        // 늦은 바운스가 무효화한 스냅샷(version 4) — 다시 세고, 그 사이 또 무효화됐으면 저장이 져야 한다
        Campaign done = campaignWithStatus(CAMPAIGN_ID, CampaignStatus.COMPLETED, Instant.now().minus(2, ChronoUnit.HOURS));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(done));
        when(messages.findCountSnapshots(any())).thenReturn(java.util.Map.of(CAMPAIGN_ID,
                new MailMessageRepository.CountSnapshot(4, null)));
        MessageCounts fresh = new MessageCounts(100, 0, 0, 96, 1, 3, 0);
        when(messages.countByCampaigns(List.of(CAMPAIGN_ID))).thenReturn(java.util.Map.of(CAMPAIGN_ID, fresh));

        CampaignView view = service.get(CAMPAIGN_ID);

        assertThat(view.bounced()).isEqualTo(3);
        verify(messages).saveCountSnapshot(eq(CAMPAIGN_ID), eq(4L), eq(fresh), any());
    }

    @Test
    void view_ofSettledCampaign_withoutSnapshotRow_insertsOnlyIfStillAbsent() {
        Campaign aborted = campaignWithStatus(CAMPAIGN_ID, CampaignStatus.CANCELED, Instant.now().minus(1, ChronoUnit.DAYS));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(aborted));
        MessageCounts fresh = new MessageCounts(50, 0, 0, 20, 0, 0, 0);
        when(messages.countByCampaigns(List.of(CAMPAIGN_ID))).thenReturn(java.util.Map.of(CAMPAIGN_ID, fresh));

        service.get(CAMPAIGN_ID);

        verify(messages).saveCountSnapshot(eq(CAMPAIGN_ID), org.mockito.ArgumentMatchers.isNull(), eq(fresh), any());
    }

    @Test
    void view_ofJustCompletedCampaign_countsLiveAndStoresNothing() {
        // 끝난 지 5분 — 스위퍼 재발행이나 지연 종료가 아직 숫자를 바꿀 수 있다
        Campaign done = campaignWithStatus(CAMPAIGN_ID, CampaignStatus.COMPLETED, Instant.now().minus(5, ChronoUnit.MINUTES));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(done));
        stubViewCounts(10, 0);

        service.get(CAMPAIGN_ID);

        verify(messages, never()).findCountSnapshots(any());
        verify(messages, never()).saveCountSnapshot(any(), any(), any(), any());
    }

    @Test
    void view_ofPlainCampaign_hasNullVariants() {
        Campaign existing = Campaign.draft("Hello", "<p>Hi</p>");
        existing.setWorkspaceId(WS);
        existing.setId(CAMPAIGN_ID);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(existing));
        stubViewCounts(1, 0);

        CampaignView view = service.get(CAMPAIGN_ID);

        assertThat(view.variants()).isNull();
        verify(messages, never()).countByCampaignAndVariant(CAMPAIGN_ID);
    }

    @Test
    void create_winnerFlow_enqueuesOnlyTheTestBatchAndSchedulesEvaluation() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(100, 100);

        // 100명 × 20% = 테스트군 20명(안별 10명) — 등록 시 최소 표본 하한(ARCH-7)을 딱 넘긴다.
        // 홀드아웃 행은 저장되되 발행되지 않아야 한다.
        List<String> recipients = java.util.stream.IntStream.range(0, 100)
                .mapToObj(i -> "user" + i + "@example.com").toList();
        Instant before = Instant.now();

        service.create(new CreateCampaignRequest(
                "Hello", "<p>A body</p>", recipients, null, null, null, null, null,
                "Hello B", "<p>B body</p>", null, null, 20, "OPEN", 30, null, null, null, null, null));

        ArgumentCaptor<Campaign> campaignCaptor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(campaignCaptor.capture());
        Campaign saved = campaignCaptor.getValue();
        assertThat(saved.hasWinnerFlow()).isTrue();
        assertThat(saved.getAbTestPercent()).isEqualTo(20);
        assertThat(saved.getAbEvalMetric()).isEqualTo("OPEN");
        assertThat(saved.getAbEvalWaitMinutes()).isEqualTo(30);

        List<MailMessage> queued = capturedSavedMessages();
        assertThat(queued).hasSize(100);
        List<MailMessage> tested = queued.stream().filter(m -> m.getVariant() != null).toList();
        List<MailMessage> held = queued.stream().filter(m -> m.getVariant() == null).toList();
        assertThat(tested).isNotEmpty();
        assertThat(held).isNotEmpty();
        // 테스트군만 발행되고 홀드아웃은 승자가 정해질 때까지 기다린다
        for (MailMessage m : tested) verify(mailQueue).enqueue(m.getId());
        for (MailMessage m : held) verify(mailQueue, never()).enqueue(m.getId());

        ArgumentCaptor<Instant> evaluateAt = ArgumentCaptor.forClass(Instant.class);
        verify(campaigns).scheduleAbEvaluation(eq(CAMPAIGN_ID), evaluateAt.capture());
        assertThat(evaluateAt.getValue()).isAfter(before);
    }

    @Test
    void create_winnerFlow_defaultsMetricToOpenAndWaitToSixtyMinutes() {
        stubCampaignSaveAssigningId();
        stubMessageSaveAllAssigningIds();
        stubViewCounts(100, 100);

        service.create(new CreateCampaignRequest(
                "Hello", "<p>A body</p>",
                java.util.stream.IntStream.range(0, 100).mapToObj(i -> "user" + i + "@example.com").toList(),
                null, null, null, null, null,
                "Hello B", null, null, null, 20, null, null, null, null, null, null, null));

        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getAbEvalMetric()).isEqualTo("OPEN");
        assertThat(captor.getValue().getAbEvalWaitMinutes()).isEqualTo(60);
    }

    @Test
    void create_winnerFlow_rejectsWhenTheTestGroupIsTooSmallToJudge() {
        // 30명 × 20% = 6명(안별 3명) — 이대로 두면 판정은 24시간 유예 끝에 약한 근거로 확정된다.
        // 등록 때 막고 대안(비율↑·대상↑·제목 A/B)을 말해주는 편이 낫다(ARCH-7)
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>A</p>",
                java.util.stream.IntStream.range(0, 30).mapToObj(i -> "user" + i + "@example.com").toList(),
                null, null, null, null, null,
                "Hello B", null, null, null, 20, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("안별로 최소 10명")
                .hasMessageContaining("30명");

        verify(campaigns, never()).save(any());
        verifyNoInteractions(mailQueue);
    }

    @Test
    void create_withAbTestPercentButNoBContent_throwsIllegalArgument() {
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null, null, null, null,
                null, null, null, null, 20, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("A/B content");

        verifyNoInteractions(campaigns, messages, mailQueue);
    }

    @Test
    void create_withAbTestPercentOutOfRange_throwsIllegalArgument() {
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null, null, null, null,
                "Hello B", null, null, null, 4, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("abTestPercent");

        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null, null, null, null,
                "Hello B", null, null, null, 91, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("abTestPercent");

        verifyNoInteractions(campaigns, messages, mailQueue);
    }

    @Test
    void create_withBadEvalMetric_throwsIllegalArgument() {
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Hello", "<p>Hi</p>", List.of("a@example.com"), null, null, null, null, null,
                "Hello B", null, null, null, 20, "BOUNCE", null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("abEvalMetric");

        verifyNoInteractions(campaigns, messages, mailQueue);
    }

    /** First generated address the assigner puts on {@code variant} at the given split. */
    private static String firstEmailWithVariant(String variant, int splitPercent) {
        for (int i = 0; i < 1000; i++) {
            String email = "user" + i + "@example.com";
            if (variant.equals(AbVariantAssigner.assign(email, splitPercent))) {
                return email;
            }
        }
        throw new IllegalStateException("no email found for variant " + variant);
    }

    /** First generated address the holdout assigner holds back (or not) at the given shares. */
    private static String firstEmailWithHoldout(boolean held, int testPercent, int splitPercent) {
        for (int i = 0; i < 1000; i++) {
            String email = "user" + i + "@example.com";
            if (held == (AbVariantAssigner.assignWithHoldout(email, testPercent, splitPercent) == null)) {
                return email;
            }
        }
        throw new IllegalStateException("no email found with held=" + held);
    }

    @Test
    void create_withEmptyRecipientsAndNoListId_throwsIllegalArgument() {
        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Subject", "<p>Body</p>", List.of(), null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> service.create(new CreateCampaignRequest(
                "Subject", "<p>Body</p>", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        // 검증이 저장보다 앞 — 실패한 등록이 잡 없는 QUEUED 행(고아)을 남기지 않는다(ARCH-5)
        verify(campaigns, never()).save(any());
        verify(messages, never()).saveAll(anyList());
        verifyNoInteractions(mailQueue);
    }

    @Test
    void saveDraft_persistsDraftWithoutQueueingAnything() {
        stubCampaignSaveAssigningId();
        stubViewCounts(0, 0);

        CampaignView view = service.saveDraft(new CreateCampaignRequest(
                "초안 제목", "<p>쓰다 만 본문</p>", List.of("a@example.com", "b@example.com"),
                null, null, null, null, null, null, null, null, null, null, null, null,
                "여름 세일 준비", null, null, null, null));

        assertThat(view.status()).isEqualTo(CampaignStatus.DRAFT);
        ArgumentCaptor<Campaign> captor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaigns).save(captor.capture());
        assertThat(captor.getValue().getDraftRecipients()).isEqualTo("a@example.com\nb@example.com");
        verifyNoInteractions(mailQueue);
        verify(messages, never()).saveAll(anyList());
    }

    @Test
    void saveDraft_rejectsACompletelyEmptyForm() {
        assertThatThrownBy(() -> service.saveDraft(new CreateCampaignRequest(
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(campaigns, never()).save(any());
    }

    @Test
    void deleteDraft_refusesToDeleteALaunchedCampaign() {
        Campaign launched = Campaign.draft("s", "b");
        launched.setWorkspaceId(WS);
        launched.setId(CAMPAIGN_ID);
        launched.setStatus(CampaignStatus.QUEUED);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(launched));

        assertThatThrownBy(() -> service.deleteDraft(CAMPAIGN_ID))
                .isInstanceOf(IllegalStateException.class);
        verify(campaigns, never()).deleteById(anyLong());
    }
}
