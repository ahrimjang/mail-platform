package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.MessageStatus;
import io.github.ahrimjang.mail.core.domain.Campaign;
import io.github.ahrimjang.mail.core.domain.Contact;
import io.github.ahrimjang.mail.core.domain.MailMessage;
import io.github.ahrimjang.mail.core.domain.Suppression;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailQueue;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.SendRateLimiter;
import io.github.ahrimjang.mail.core.port.SuppressionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailDispatchServiceTest {

    /** The acting tenant every scoped call resolves to in these tests. */
    private static final long WS = 7L;

    @Mock
    private WorkspaceContext ctx;

    @BeforeEach
    void stubWorkspaceContext() {
        org.mockito.Mockito.lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
    }

    private static final String BASE_URL = "http://localhost:8080";
    private static final Long MESSAGE_ID = 42L;
    private static final Long CAMPAIGN_ID = 7L;
    private static final String RECIPIENT = "user@example.com";
    /** claim 이 찍은 updatedAt — 종료 기록은 이 토큰이 유효할 때만 쓰인다. */
    private static final java.time.Instant CLAIMED = java.time.Instant.parse("2026-09-11T00:00:00Z");

    @Mock
    private MailMessageRepository messages;
    @Mock
    private CampaignRepository campaigns;
    @Mock
    private MailSender sender;
    @Mock
    private SuppressionRepository suppressions;
    @Mock
    private ContactRepository contacts;
    @Mock
    private SendRateLimiter rateLimiter;
    @Mock
    private MailQueue queue;

    @org.mockito.Mock
    private NotificationService notifications;   // mock 기본 no-op — 완료 알림 검증 테스트에서만 확인

    private MailDispatchService service;

    @BeforeEach
    void setUp() {
        // Real assembly collaborators keep the produced HTML realistic; only ports are mocked.
        service = new MailDispatchService(messages, campaigns, sender, suppressions,
                new TrackingRewriter(new TrackingLinkSigner("test-secret")), new TemplateRenderer(), contacts, rateLimiter, queue,
                notifications, BASE_URL);
        // Most tests run with an unlimited workspace; the throttle tests override this.
        org.mockito.Mockito.lenient().when(rateLimiter.tryAcquire(anyLong())).thenReturn(true);
    }

    private MailMessage queuedMessage(Long contactId) {
        MailMessage message = MailMessage.queued(CAMPAIGN_ID, RECIPIENT, contactId);
        message.setId(MESSAGE_ID);
        return message;
    }

    private Campaign campaign(String subject, String body) {
        Campaign campaign = Campaign.draft(subject, body);
        campaign.setWorkspaceId(WS);
        campaign.setId(CAMPAIGN_ID);
        return campaign;
    }

    @Test
    void dispatchOne_skipsWhenClaimLost() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("subject", "body")));
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.empty());

        service.dispatchOne(MESSAGE_ID);

        verify(messages, never()).finish(any(), any(), any(), any(), any());
        verify(sender, never()).send(anyString(), anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void dispatchOne_throttledMessageIsParkedWithoutClaiming() {
        // Over the workspace's rate: the message must stay PENDING (no claim —
        // a claim would strand it in SENDING for the stale window) and come
        // back through the delay queue instead.
        MailMessage message = queuedMessage(null);
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("subject", "body")));
        when(rateLimiter.tryAcquire(WS)).thenReturn(false);

        service.dispatchOne(MESSAGE_ID);

        verify(queue).enqueueThrottled(MESSAGE_ID);
        verify(messages, never()).claim(anyLong(), any());
        verify(messages, never()).finish(any(), any(), any(), any(), any());
    }

    @Test
    void dispatchOne_finishedRedeliveryDoesNotSpendAToken() {
        // A redelivered job whose message already finished must not consume
        // rate budget another tenant-visible send could have used.
        MailMessage message = queuedMessage(null);
        message.markSent();
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));

        service.dispatchOne(MESSAGE_ID);

        verify(rateLimiter, never()).tryAcquire(anyLong());
        verify(messages, never()).claim(anyLong(), any());
    }

    @Test
    void dispatchOne_marksFailedWhenCampaignMissing() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.empty());

        service.dispatchOne(MESSAGE_ID);

        // 종료 기록은 claim 토큰이 붙은 조건부 UPDATE 로 — blind save 가 아니다(ARCH-4)
        verify(messages).finish(eq(MESSAGE_ID), eq(CLAIMED), eq(MessageStatus.FAILED), anyString(), any());
        verify(sender, never()).send(anyString(), anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void dispatchOne_marksSuppressedWithoutSending() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("subject", "body")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(true);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        verify(messages).finish(eq(MESSAGE_ID), eq(CLAIMED), eq(MessageStatus.SUPPRESSED), org.mockito.ArgumentMatchers.isNull(), any());
        verify(sender, never()).send(anyString(), anyString(), anyString(), anyString(), any(), any(), any());
        // 어차피 안 나가는 주소에 발송 토큰을 쓰지 않는다(ARCH-10)
        verify(rateLimiter, never()).tryAcquire(anyLong());
    }

    @Test
    void dispatchOne_sendsAndMarksSentOnHappyPath() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("Hello", "<p>Body</p>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> recipient = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> messageId = ArgumentCaptor.forClass(String.class);
        verify(sender).send(recipient.capture(), subject.capture(), body.capture(), messageId.capture(), any(), any(), any());
        assertThat(recipient.getValue()).isEqualTo(RECIPIENT);
        assertThat(subject.getValue()).isEqualTo("Hello");
        assertThat(body.getValue()).contains("<p>Body</p>");
        assertThat(messageId.getValue()).isEqualTo(String.valueOf(MESSAGE_ID));

        verify(messages).finish(eq(MESSAGE_ID), eq(CLAIMED), eq(MessageStatus.SENT), org.mockito.ArgumentMatchers.isNull(), any());
    }

    @Test
    void dispatchOne_passesCampaignSenderIdentityToTheMailSender() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign withSender = campaign("Hello", "<p>Body</p>");
        withSender.setSenderName("Acme 팀");
        withSender.setSenderEmail("hello@acme.io");
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(withSender));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        verify(sender).send(eq(RECIPIENT), anyString(), anyString(), anyString(),
                eq("Acme 팀"), eq("hello@acme.io"), any());
    }

    @Test
    void dispatchOne_passesOneClickUnsubscribeUrlAndReplyTo() throws Exception {
        // List-Unsubscribe 헤더가 없으면 수신자는 "수신거부" 대신 "스팸 신고"를 누르고,
        // 그 비율은 SES 계정 전체의 평판에 꽂힌다. 헤더가 실제로 실려 나가는지 고정한다.
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign withReplyTo = campaign("Hello", "<p>Body</p>");
        withReplyTo.setReplyTo("team@acme.io");
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(withReplyTo));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<MailSender.Options> options = ArgumentCaptor.forClass(MailSender.Options.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), anyString(), body.capture(), anyString(),
                any(), any(), options.capture());
        assertThat(options.getValue().replyTo()).isEqualTo("team@acme.io");
        // 헤더와 본문 링크가 같은 곳을 가리켜야 한다 — 다르면 한쪽만 동작한다
        assertThat(options.getValue().listUnsubscribeUrl())
                .endsWith("/api/unsubscribe/" + message.getUnsubToken());
        assertThat(body.getValue()).contains(options.getValue().listUnsubscribeUrl());
    }

    @Test
    void dispatchOne_personalizesFromContactVariables() throws Exception {
        Long contactId = 99L;
        MailMessage message = queuedMessage(contactId);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(
                Optional.of(campaign("Hi {{firstName}}", "<p>Dear {{firstName}}</p>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(contacts.findById(contactId)).thenReturn(
                Optional.of(Contact.of(RECIPIENT, "Ahrim", "Jang", Map.of())));
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("Hi Ahrim");
        assertThat(body.getValue()).contains("<p>Dear Ahrim</p>");
    }

    @Test
    void dispatchOne_fillsNameVariable_fromContactAsLastPlusFirst() throws Exception {
        // 에디터 기본 문구·플레이스홀더가 전부 {{name}} 을 권하는데 채워주는 곳이 없어
        // "안녕하세요 님"으로 나가고 있었다. 성+이름(한국식 순서)으로 채운다.
        long contactId = 77L;
        MailMessage message = queuedMessage(contactId);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(
                Optional.of(campaign("{{name}}님께", "<p>안녕하세요 {{name}}님</p>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(contacts.findById(contactId)).thenReturn(
                Optional.of(Contact.of(RECIPIENT, "길동", "홍", Map.of())));
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("홍길동님께");
        assertThat(body.getValue()).contains("안녕하세요 홍길동님");
    }

    @Test
    void dispatchOne_fillsNameVariable_fromEmailLocalPartForRawRecipient() throws Exception {
        // 직접 입력 수신자는 이름이 없다 — 빈칸 대신 이메일 아이디로 대체한다
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(
                Optional.of(campaign("Hello", "<p>안녕하세요 {{name}}님</p>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), anyString(), body.capture(), anyString(), any(), any(), any());
        String localPart = RECIPIENT.substring(0, RECIPIENT.indexOf('@'));
        assertThat(body.getValue()).contains("안녕하세요 " + localPart + "님");
        assertThat(body.getValue()).doesNotContain("안녕하세요 님");
    }

    @Test
    void dispatchOne_rendersEmailVariableForRawRecipient() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(
                Optional.of(campaign("Welcome", "<p>Sent to {{email}}</p>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), eq("Welcome"), body.capture(), anyString(), any(), any(), any());
        assertThat(body.getValue()).contains("<p>Sent to " + RECIPIENT + "</p>");
        // Raw recipients have no contact link, so the contact port must not be hit.
        verify(contacts, never()).findById(anyLong());
    }

    @Test
    void aFreePlanCampaign_carriesTheServiceLine_belowTheUnsubscribeNotice_untracked() throws Exception {
        MailMessage message = queuedMessage(null);
        Campaign free = campaign("Notice", "<p>body</p>");
        free.setFreePlanFooter(true);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(free));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), anyString(), body.capture(), anyString(), any(), any(), any());
        String html = body.getValue();
        // 랜딩으로 바로 가는 링크 — 클릭 추적 주소로 바뀌지 않는다
        assertThat(html).contains("href=\"" + BASE_URL + "/?ref=footer\"");
        assertThat(html).contains("로 보낸 메일입니다");
        assertThat(html.indexOf("ref=footer")).isGreaterThan(html.indexOf("Unsubscribe"));
    }

    @Test
    void aPaidPlanCampaign_hasNoServiceLine() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("Notice", "<p>body</p>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), anyString(), body.capture(), anyString(), any(), any(), any());
        assertThat(body.getValue()).doesNotContain("ref=footer").doesNotContain("로 보낸 메일입니다");
    }

    @Test
    void dispatchOne_assemblesTrackedHtmlWithUnsubscribeAndOpenPixel() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(
                Optional.of(campaign("Deals", "<a href=\"https://example.com/deal\">deal</a>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), anyString(), body.capture(), anyString(), any(), any(), any());
        String html = body.getValue();
        // Original link is rewritten through the click-tracking redirect.
        assertThat(html).doesNotContain("href=\"https://example.com/deal\"");
        assertThat(html).contains(BASE_URL + "/api/track/click/" + message.getTrackingToken() + "?u=");
        assertThat(html).contains(BASE_URL + "/api/unsubscribe/" + message.getUnsubToken());
        assertThat(html).contains(BASE_URL + "/api/track/open/" + message.getTrackingToken());
    }

    @Test
    void dispatchOne_putsFooterAndPixelInsideBodyOfAFullHtmlDocument() throws Exception {
        // 완성형 HTML 이면 </body> 앞에 들어가야 한다 — 뒤에 붙으면 문서 밖이라 버려질 수 있다
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(
                Optional.of(campaign("Deals", "<html><body><p>본문</p></body></html>")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), anyString(), body.capture(), anyString(), any(), any(), any());
        String html = body.getValue();
        assertThat(html).endsWith("</body></html>");
        assertThat(html.indexOf("/api/unsubscribe/")).isLessThan(html.indexOf("</body>"));
        assertThat(html.indexOf("/api/track/open/")).isLessThan(html.indexOf("</body>"));
    }

    @Test
    void dispatchOne_variantB_rendersTheBSubjectAndBody() throws Exception {
        MailMessage message = queuedMessage(null);
        message.setVariant("B");
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign abCampaign = campaign("Hello A", "<p>Body A</p>");
        abCampaign.setAbSubjectB("Hello B");
        abCampaign.setAbBodyB("<p>Body B</p>");
        abCampaign.setAbSplitPercent(50);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(abCampaign));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("Hello B");
        assertThat(body.getValue()).contains("<p>Body B</p>");
        assertThat(body.getValue()).doesNotContain("<p>Body A</p>");
    }

    @Test
    void dispatchOne_variantBWithSubjectOnlyTest_keepsTheSharedBody() throws Exception {
        MailMessage message = queuedMessage(null);
        message.setVariant("B");
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign abCampaign = campaign("Hello A", "<p>Shared body</p>");
        abCampaign.setAbSubjectB("Hello B");
        abCampaign.setAbSplitPercent(50);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(abCampaign));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("Hello B");
        assertThat(body.getValue()).contains("<p>Shared body</p>");
    }

    @Test
    void dispatchOne_variantA_rendersTheACampaignContent() throws Exception {
        MailMessage message = queuedMessage(null);
        message.setVariant("A");
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign abCampaign = campaign("Hello A", "<p>Body A</p>");
        abCampaign.setAbSubjectB("Hello B");
        abCampaign.setAbBodyB("<p>Body B</p>");
        abCampaign.setAbSplitPercent(50);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(abCampaign));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("Hello A");
        assertThat(body.getValue()).contains("<p>Body A</p>");
        assertThat(body.getValue()).doesNotContain("<p>Body B</p>");
    }

    @Test
    void dispatchOne_heldMessageOfDecidedCampaign_rendersTheWinnerContent() throws Exception {
        // Held rows keep variant null forever; once the campaign has a winner,
        // dispatch renders the winner's content without rewriting the row.
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign abCampaign = campaign("Hello A", "<p>Body A</p>");
        abCampaign.setAbSubjectB("Hello B");
        abCampaign.setAbBodyB("<p>Body B</p>");
        abCampaign.setAbSplitPercent(50);
        abCampaign.setAbTestPercent(20);
        abCampaign.setAbWinner("B");
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(abCampaign));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("Hello B");
        assertThat(body.getValue()).contains("<p>Body B</p>");
        assertThat(body.getValue()).doesNotContain("<p>Body A</p>");
    }

    @Test
    void dispatchOne_variantNullWithoutWinner_rendersTheACampaignContent() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        Campaign abCampaign = campaign("Hello A", "<p>Body A</p>");
        abCampaign.setAbSubjectB("Hello B");
        abCampaign.setAbBodyB("<p>Body B</p>");
        abCampaign.setAbSplitPercent(50);
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(abCampaign));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(RECIPIENT), subject.capture(), body.capture(), anyString(), any(), any(), any());
        assertThat(subject.getValue()).isEqualTo("Hello A");
        assertThat(body.getValue()).contains("<p>Body A</p>");
        assertThat(body.getValue()).doesNotContain("<p>Body B</p>");
    }

    @Test
    void dispatchOne_marksBouncedAndSuppressesOnSendFailure() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("subject", "body")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);
        doThrow(new MailSender.MailSendException("mailbox unavailable"))
                .when(sender).send(anyString(), anyString(), anyString(), anyString(), any(), any(), any());

        service.dispatchOne(MESSAGE_ID);

        verify(messages).finish(eq(MESSAGE_ID), eq(CLAIMED), eq(MessageStatus.BOUNCED), eq("mailbox unavailable"), any());

        ArgumentCaptor<Suppression> suppression = ArgumentCaptor.forClass(Suppression.class);
        verify(suppressions).save(suppression.capture());
        assertThat(suppression.getValue().getEmail()).isEqualTo(RECIPIENT);
        assertThat(suppression.getValue().getReason()).isEqualTo("bounce");
    }

    @Test
    void dispatchOne_completesCampaignWhenQueueDrained() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("subject", "body")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(false);

        service.dispatchOne(MESSAGE_ID);

        verify(campaigns).completeIfSending(CAMPAIGN_ID);
    }

    @Test
    void dispatchOne_doesNotCompleteWhileMessagesStillInFlight() throws Exception {
        MailMessage message = queuedMessage(null);
        when(messages.claim(eq(MESSAGE_ID), any(Duration.class))).thenReturn(Optional.of(CLAIMED));
        when(messages.findById(MESSAGE_ID)).thenReturn(Optional.of(message));
        when(campaigns.findById(CAMPAIGN_ID)).thenReturn(Optional.of(campaign("subject", "body")));
        when(suppressions.existsByWorkspaceAndEmail(WS, RECIPIENT)).thenReturn(false);
        // pending drained but one message is claimed (SENDING) by a concurrent consumer
        when(messages.hasPendingOrSending(CAMPAIGN_ID)).thenReturn(true);

        service.dispatchOne(MESSAGE_ID);

        verify(campaigns, never()).completeIfSending(CAMPAIGN_ID);
    }
}
