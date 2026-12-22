package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.SubscribeRequest;
import io.github.ahrimjang.mail.core.domain.Contact;
import io.github.ahrimjang.mail.core.domain.ContactList;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.ContactListRepository;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PublicSubscriptionServiceTest {

    private static final long WS = 7L;
    private static final String KEY = "opk_valid";

    @Mock WorkspaceRepository workspaces;
    @Mock ContactRepository contacts;
    @Mock ContactListRepository lists;
    @Mock PlanLimits planLimits;
    @Mock WorkspaceContext ctx;
    @Mock io.github.ahrimjang.mail.core.port.SubscriptionConsentRepository consents;
    @Mock io.github.ahrimjang.mail.core.port.MailSender sender;

    PublicSubscriptionService service;

    private Workspace workspace;

    @BeforeEach
    void setUp() {
        org.mockito.MockitoAnnotations.openMocks(this);
        service = new PublicSubscriptionService(workspaces, contacts, lists, planLimits, ctx, consents, sender, "https://app.example");
        workspace = Workspace.of("acme");
        workspace.setId(WS);
        workspace.setApiKey(KEY);
        lenient().when(workspaces.findByApiKey(KEY)).thenReturn(Optional.of(workspace));
    }

    @Test
    void subscribe_invalidKey_unauthorized() {
        when(workspaces.findByApiKey("opk_wrong")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.subscribe("opk_wrong",
                new SubscribeRequest("a@x.com", null, null, null)))
                .isInstanceOf(InvalidApiKeyException.class);
        assertThatThrownBy(() -> service.subscribe(null,
                new SubscribeRequest("a@x.com", null, null, null)))
                .isInstanceOf(InvalidApiKeyException.class);
        verify(contacts, never()).save(any());
    }

    @Test
    void subscribe_newAddress_createsContactWithApiConsent() {
        when(contacts.findByWorkspaceAndEmail(WS, "new@x.com")).thenReturn(Optional.empty());
        when(contacts.save(any())).thenAnswer(inv -> inv.getArgument(0));

        boolean created = service.subscribe(KEY, new SubscribeRequest("new@x.com", "길동", "홍", null));

        assertThat(created).isTrue();
        ArgumentCaptor<Contact> saved = ArgumentCaptor.forClass(Contact.class);
        verify(contacts).save(saved.capture());
        assertThat(saved.getValue().getWorkspaceId()).isEqualTo(WS);
        assertThat(saved.getValue().getConsentSource()).isEqualTo("API");   // 구독 신청 = 동의
        assertThat(saved.getValue().getConsentedAt()).isNotNull();
        verify(planLimits).assertContactsAddable(WS, 1);
    }

    @Test
    void subscribe_existingAddress_isIdempotentAndSkipsLimitCheck() {
        Contact existing = Contact.of("dup@x.com", null, null, null);
        existing.setId(11L);
        existing.setWorkspaceId(WS);
        when(contacts.findByWorkspaceAndEmail(WS, "dup@x.com")).thenReturn(Optional.of(existing));

        boolean created = service.subscribe(KEY, new SubscribeRequest("dup@x.com", null, null, null));

        assertThat(created).isFalse();
        verify(contacts, never()).save(any());
        verify(planLimits, never()).assertContactsAddable(anyLong(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void subscribe_withList_addsMembership() {
        Contact existing = Contact.of("dup@x.com", null, null, null);
        existing.setId(11L);
        existing.setWorkspaceId(WS);
        when(contacts.findByWorkspaceAndEmail(WS, "dup@x.com")).thenReturn(Optional.of(existing));
        ContactList list = new ContactList();
        list.setId(3L);
        list.setWorkspaceId(WS);
        when(lists.findById(3L)).thenReturn(Optional.of(list));

        service.subscribe(KEY, new SubscribeRequest("dup@x.com", null, null, 3L));

        verify(lists).addMember(3L, 11L);
    }

    @Test
    void subscribe_foreignList_notFound() {
        Contact existing = Contact.of("dup@x.com", null, null, null);
        existing.setId(11L);
        existing.setWorkspaceId(WS);
        when(contacts.findByWorkspaceAndEmail(WS, "dup@x.com")).thenReturn(Optional.of(existing));
        ContactList foreign = new ContactList();
        foreign.setId(3L);
        foreign.setWorkspaceId(99L);   // 남의 리스트 — 존재를 숨긴다
        when(lists.findById(3L)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.subscribe(KEY, new SubscribeRequest("dup@x.com", null, null, 3L)))
                .isInstanceOf(java.util.NoSuchElementException.class);
        verify(lists, never()).addMember(anyLong(), anyLong());
    }

    @Test
    void issueApiKey_adminOnly_andReplacesKey() {
        when(ctx.isAdmin()).thenReturn(true);
        when(ctx.currentWorkspaceId()).thenReturn(WS);
        when(workspaces.findById(WS)).thenReturn(Optional.of(workspace));
        when(workspaces.save(any())).thenAnswer(inv -> inv.getArgument(0));

        String key = service.issueApiKey();

        assertThat(key).startsWith("opk_").hasSize(52);
        assertThat(workspace.getApiKey()).isEqualTo(key);   // 이전 키 즉시 대체
    }

    @Test
    void issueApiKey_nonAdmin_forbidden() {
        when(ctx.isAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.issueApiKey()).isInstanceOf(ForbiddenException.class);
        verify(workspaces, never()).save(any());
    }

    // ── 이중 동의 ─────────────────────────────────────────────────────────

    private static io.github.ahrimjang.mail.common.SubscribeRequest req(String email, Long listId) {
        return new io.github.ahrimjang.mail.common.SubscribeRequest(email, "지민", null, listId);
    }

    @Test
    void withDoubleOptIn_aNewAddressIsNotAContactYet_andGetsAConfirmationMail() throws Exception {
        when(consents.doubleOptInEnabled(WS)).thenReturn(true);
        when(contacts.findByWorkspaceAndEmail(WS, "New@Example.com")).thenReturn(Optional.empty());
        when(consents.claimMailSend(org.mockito.ArgumentMatchers.eq(WS), org.mockito.ArgumentMatchers.eq("new@example.com"),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        // 저장소가 돌려준 토큰(이미 대기 중이면 기존 토큰)이 메일 링크에 실린다
        when(consents.savePending(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn("kept-token");

        var outcome = service.subscribe(KEY, req("New@Example.com", null), "203.0.113.9");

        org.assertj.core.api.Assertions.assertThat(outcome)
                .isEqualTo(PublicSubscriptionService.Outcome.PENDING_CONFIRMATION);
        verify(contacts, never()).save(org.mockito.ArgumentMatchers.any());   // 확정 전에는 발송 대상이 아니다
        verify(consents).savePending(org.mockito.ArgumentMatchers.eq(WS), org.mockito.ArgumentMatchers.eq("new@example.com"),
                org.mockito.ArgumentMatchers.eq("지민"), org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("203.0.113.9"), org.mockito.ArgumentMatchers.any());
        var body = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(sender).send(org.mockito.ArgumentMatchers.eq("new@example.com"), org.mockito.ArgumentMatchers.anyString(), body.capture(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq("acme"), org.mockito.ArgumentMatchers.isNull());
        org.assertj.core.api.Assertions.assertThat(body.getValue())
                .contains("https://app.example/api/public/subscribe/confirm?token=kept-token");
    }

    @Test
    void aRepeatedRequestWithinTheCooldown_staysPending_butSendsNoSecondMail() throws Exception {
        when(consents.doubleOptInEnabled(WS)).thenReturn(true);
        when(contacts.findByWorkspaceAndEmail(WS, "new@example.com")).thenReturn(Optional.empty());
        when(consents.claimMailSend(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(false);

        service.subscribe(KEY, req("new@example.com", null), null);

        org.mockito.Mockito.verifyNoInteractions(sender);
    }

    @Test
    void theHourlyCap_stopsConfirmationMails_soTheFormCannotBeUsedToFloodInboxes() {
        when(consents.doubleOptInEnabled(WS)).thenReturn(true);
        when(contacts.findByWorkspaceAndEmail(WS, "new@example.com")).thenReturn(Optional.empty());
        when(consents.countMailsSince(org.mockito.ArgumentMatchers.eq(WS), org.mockito.ArgumentMatchers.any()))
                .thenReturn((long) PublicSubscriptionService.MAILS_PER_HOUR);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.subscribe(KEY, req("new@example.com", null), null))
                .isInstanceOf(RateLimitExceededException.class);
        org.mockito.Mockito.verifyNoInteractions(sender);
    }

    @Test
    void confirming_createsTheContact_joinsTheList_andRecordsWhenAndFromWhere() {
        var consent = new io.github.ahrimjang.mail.core.port.SubscriptionConsentRepository.Consent(
                WS, "new@example.com", "지민", null, 3L, java.time.Instant.now(), null);
        when(consents.findByToken("tok")).thenReturn(Optional.of(consent));
        when(contacts.findByWorkspaceAndEmail(WS, "new@example.com")).thenReturn(Optional.empty());
        when(contacts.save(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            io.github.ahrimjang.mail.core.domain.Contact c = inv.getArgument(0);
            c.setId(21L);
            return c;
        });
        io.github.ahrimjang.mail.core.domain.ContactList list = org.mockito.Mockito.mock(io.github.ahrimjang.mail.core.domain.ContactList.class);
        when(list.getWorkspaceId()).thenReturn(WS);
        when(list.getId()).thenReturn(3L);
        when(lists.findById(3L)).thenReturn(Optional.of(list));

        org.assertj.core.api.Assertions.assertThat(service.confirm("tok", "198.51.100.7")).isTrue();

        var saved = org.mockito.ArgumentCaptor.forClass(io.github.ahrimjang.mail.core.domain.Contact.class);
        verify(contacts).save(saved.capture());
        org.assertj.core.api.Assertions.assertThat(saved.getValue().getConsentSource()).isEqualTo("API_CONFIRMED");
        verify(lists).addMember(3L, 21L);
        verify(consents).markConfirmed(org.mockito.ArgumentMatchers.eq("tok"), org.mockito.ArgumentMatchers.eq("198.51.100.7"),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void anExpiredOrUnknownLink_confirmsNothing() {
        when(consents.findByToken("gone")).thenReturn(Optional.empty());
        var stale = new io.github.ahrimjang.mail.core.port.SubscriptionConsentRepository.Consent(
                WS, "old@example.com", null, null, null,
                java.time.Instant.now().minus(java.time.Duration.ofDays(8)), null);
        when(consents.findByToken("stale")).thenReturn(Optional.of(stale));

        org.assertj.core.api.Assertions.assertThat(service.confirm("gone", null)).isFalse();
        org.assertj.core.api.Assertions.assertThat(service.confirm("stale", null)).isFalse();
        verify(contacts, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void withoutDoubleOptIn_theRequestIsStillRecordedAsEvidence() {
        when(contacts.findByWorkspaceAndEmail(WS, "new@example.com")).thenReturn(Optional.empty());
        when(contacts.save(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> inv.getArgument(0));

        var outcome = service.subscribe(KEY, req("new@example.com", null), "203.0.113.9");

        org.assertj.core.api.Assertions.assertThat(outcome).isEqualTo(PublicSubscriptionService.Outcome.CREATED);
        verify(consents).saveConfirmed(org.mockito.ArgumentMatchers.eq(WS), org.mockito.ArgumentMatchers.eq("new@example.com"),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq("203.0.113.9"), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verifyNoInteractions(sender);
    }

    @Test
    void theConsentExport_isCsv_andNeutralisesSpreadsheetFormulas() {
        when(ctx.isAdmin()).thenReturn(true);
        when(ctx.currentWorkspaceId()).thenReturn(WS);
        when(consents.export(WS)).thenReturn(java.util.List.of(
                new io.github.ahrimjang.mail.core.port.SubscriptionConsentRepository.ExportRow(
                        "=cmd@example.com", "API_CONFIRMED", java.time.Instant.parse("2026-12-22T01:00:00Z"),
                        java.time.Instant.parse("2026-12-22T00:59:00Z"), "203.0.113.9",
                        java.time.Instant.parse("2026-12-22T01:00:00Z"), "198.51.100.7")));

        String csv = service.exportConsentsCsv();

        org.assertj.core.api.Assertions.assertThat(csv).startsWith("email,consent_source,consented_at,");
        org.assertj.core.api.Assertions.assertThat(csv).contains("\"'=cmd@example.com\",\"API_CONFIRMED\"");
        org.assertj.core.api.Assertions.assertThat(csv).contains("\"198.51.100.7\"");
    }
}
