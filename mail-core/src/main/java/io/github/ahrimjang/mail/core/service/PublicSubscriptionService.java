package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.SubscribeRequest;
import io.github.ahrimjang.mail.core.domain.Contact;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.ContactListRepository;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.SubscriptionConsentRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.NoSuchElementException;

/**
 * 외부 구독 신청 연동. 고객 사이트의 구독 폼이 우리 공개 API 로 연락처를 밀어넣는
 * 경로다 — 테넌트는 JWT 가 아니라 워크스페이스 API 키(X-Api-Key)로 역해석한다
 * (추적/웹훅과 같은 공개 경로 계보).
 *
 * <p>구독 신청은 그 자체가 수신 동의이므로 consentSource 를 "API" 로 기록한다.
 * 단, 과거에 수신거부(suppression)한 주소를 여기서 자동 복구하지는 않는다 —
 * 수신거부 해제는 수신자 본인의 별도 의사표시가 필요한 영역이라 조용히 둔다.
 *
 * <p><b>이중 동의</b>(워크스페이스 설정): 켜면 신청만으로는 연락처가 되지 않는다. 확인 메일의 링크를
 * 눌러야 연락처가 만들어지고, 그 전까지는 발송 대상 어디에도 없다. 신청·확정의 시각과 IP 는
 * {@code subscription_consents} 에 남아 동의 증빙이 된다(끈 경우에도 신청 시각·IP 는 남긴다).
 * 확인 메일은 남의 주소로 가는 통로가 될 수 있어 스스로 묶는다 — 같은 주소에는
 * {@value #RESEND_COOLDOWN_MINUTES}분에 한 번, 워크스페이스당 시간당 {@value #MAILS_PER_HOUR}통까지.
 */
@Service
public class PublicSubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(PublicSubscriptionService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final WorkspaceRepository workspaces;
    private final ContactRepository contacts;
    private final ContactListRepository lists;
    private final PlanLimits planLimits;
    private final WorkspaceContext ctx;   // 콘솔용(키 발급/조회) — 공개 경로에서는 안 쓴다
    private final SubscriptionConsentRepository consents;
    private final MailSender sender;
    private final String baseUrl;

    /** 같은 주소에 확인 메일을 다시 보내기까지의 간격(분). */
    static final int RESEND_COOLDOWN_MINUTES = 10;
    /** 워크스페이스당 한 시간에 보낼 수 있는 확인 메일 수. */
    static final int MAILS_PER_HOUR = 100;
    /** 확인 링크의 유효 기간(일). */
    static final int TOKEN_VALID_DAYS = 7;

    /** 구독 신청의 결과. */
    public enum Outcome { CREATED, EXISTING, PENDING_CONFIRMATION }

    public PublicSubscriptionService(WorkspaceRepository workspaces, ContactRepository contacts,
                                     ContactListRepository lists, PlanLimits planLimits,
                                     WorkspaceContext ctx, SubscriptionConsentRepository consents,
                                     MailSender sender,
                                     @org.springframework.beans.factory.annotation.Value("${app.base-url:http://localhost:8080}") String baseUrl) {
        this.consents = consents;
        this.sender = sender;
        this.baseUrl = baseUrl;
        this.workspaces = workspaces;
        this.contacts = contacts;
        this.lists = lists;
        this.planLimits = planLimits;
        this.ctx = ctx;
    }

    /** 콘솔: 현재 워크스페이스의 API 키 (null = 미발급). ADMIN 전용. */
    public String currentApiKey() {
        requireAdmin();
        return workspaces.findById(ctx.currentWorkspaceId())
                .map(Workspace::getApiKey)
                .orElse(null);
    }

    /** 콘솔: API 키 발급/재발급 — 재발급하면 이전 키는 즉시 무효. ADMIN 전용. */
    public String issueApiKey() {
        requireAdmin();
        Workspace workspace = workspaces.findById(ctx.currentWorkspaceId())
                .orElseThrow(() -> new NoSuchElementException("workspace not found"));
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String key = "opk_" + HexFormat.of().formatHex(bytes);   // opk_ + 48 hex = 52자
        workspace.setApiKey(key);
        workspaces.save(workspace);
        log.info("구독 API 키 발급: workspace={}", workspace.getId());
        return key;
    }

    private void requireAdmin() {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("API 키는 관리자만 다룰 수 있어요.");
        }
    }

    /** 종전 시그니처 — 신규 생성 여부만 돌려준다(확인 대기는 false). */
    public boolean subscribe(String apiKey, SubscribeRequest request) {
        return subscribe(apiKey, request, null) == Outcome.CREATED;
    }

    /**
     * 공개 구독 신청. 이미 연락처인 주소는 그대로 두고 리스트 가입만 보장한다(멱등).
     * 새 주소는 이중 동의가 꺼져 있으면 바로 연락처가 되고, 켜져 있으면 확인 메일을 보내고 대기한다.
     *
     * @param clientIp 신청자의 IP — 동의 증빙으로 남긴다(모르면 null)
     */
    /** 키 검증 — 운영에서는 항상 주입된다. 없을 때(단위 테스트)만 예전 컬럼 조회로 돈다. */
    private ApiKeyService apiKeys;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setApiKeys(ApiKeyService apiKeys) {
        this.apiKeys = apiKeys;
    }

    /** 탈퇴 신청 여부 판정 — 생성자를 건드리지 않으려고 따로 주입받는다(없으면 검사하지 않는다). */
    private WorkspaceClosureService closures;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setClosures(WorkspaceClosureService closures) {
        this.closures = closures;
    }

    public Outcome subscribe(String apiKey, SubscribeRequest request, String clientIp) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new InvalidApiKeyException();
        }
        // 키 확인 — 키 테이블에서 해시로 찾고 "구독" 권한을 본다(예전 구독 키도 같은 표로 옮겨져 있다)
        ApiKeyService.Principal principal = apiKeys == null ? null
                : apiKeys.authenticate(apiKey, ApiKeyService.SUBSCRIBE);
        if (principal == null) {
            return subscribeAs(null, apiKey, request, clientIp);
        }
        // 호출 기록 — 주소 원문 대신 해시만, 결과와 함께 남긴다
        String digestSource = request.email() == null ? null : request.email().trim().toLowerCase();
        try {
            Outcome outcome = subscribeAs(principal, apiKey, request, clientIp);
            apiKeys.recordCall(principal, "subscribe", digestSource, outcome.name(), null);
            return outcome;
        } catch (RuntimeException e) {
            apiKeys.recordCall(principal, "subscribe", digestSource, "REJECTED", null);
            throw e;
        }
    }

    private Outcome subscribeAs(ApiKeyService.Principal principal, String apiKey, SubscribeRequest request,
                                String clientIp) {
        Workspace workspace = (principal == null
                ? workspaces.findByApiKey(apiKey)
                : workspaces.findById(principal.workspaceId()))
                .orElseThrow(InvalidApiKeyException::new);
        // 삭제를 신청한 워크스페이스는 새 구독을 받지 않는다 — 없는 키와 같게 답한다
        if (closures != null && closures.isClosing(workspace.getId())) {
            throw new InvalidApiKeyException();
        }
        if (request.email() == null || !request.email().contains("@")) {
            throw new IllegalArgumentException("valid email is required");
        }
        Long workspaceId = workspace.getId();
        if (request.listId() != null) {
            // 남의 리스트는 존재를 숨긴다 (404 — V16 원칙)
            lists.findById(request.listId())
                    .filter(l -> workspaceId.equals(l.getWorkspaceId()))
                    .orElseThrow(() -> new NoSuchElementException("list not found: " + request.listId()));
        }

        Contact contact = contacts.findByWorkspaceAndEmail(workspaceId, request.email()).orElse(null);
        if (contact != null) {
            if (request.listId() != null) {
                lists.addMember(request.listId(), contact.getId());
            }
            log.info("공개 구독 신청: workspace={} created=false", workspaceId);
            return Outcome.EXISTING;
        }

        planLimits.assertContactsAddable(workspaceId, 1);
        Instant now = Instant.now();
        String consentEmail = request.email().trim().toLowerCase();

        if (consents.doubleOptInEnabled(workspaceId)) {
            if (!EmailAddressValidator.isSendable(consentEmail)) {
                throw new IllegalArgumentException("valid email is required");
            }
            // 이미 대기 중인 주소면 저장소가 기존 토큰을 돌려준다(보낸 링크를 살려 둔다)
            String token = consents.savePending(workspaceId, consentEmail, request.firstName(), request.lastName(),
                    request.listId(), newToken(), clientIp, now);
            sendConfirmation(workspace, consentEmail, token, now);
            log.info("공개 구독 신청: workspace={} 확인 대기", workspaceId);
            return Outcome.PENDING_CONFIRMATION;
        }

        Contact fresh = Contact.of(request.email(), request.firstName(), request.lastName(), null);
        fresh.setWorkspaceId(workspaceId);
        // 구독 신청 자체가 동의 — 출처를 API 로 남긴다
        fresh.setConsentSource("API");
        fresh.setConsentedAt(now);
        contact = contacts.save(fresh);
        consents.saveConfirmed(workspaceId, consentEmail, request.listId(), newToken(), clientIp, now);
        if (request.listId() != null) {
            lists.addMember(request.listId(), contact.getId());
        }
        log.info("공개 구독 신청: workspace={} created=true", workspaceId);
        return Outcome.CREATED;
    }

    /**
     * 확인 메일 발송 — 간격·시간당 상한 안에서만. 상한에 걸려도 신청 자체는 대기로 남는다
     * (같은 주소가 간격 뒤 다시 신청하면 그때 나간다).
     */
    private void sendConfirmation(Workspace workspace, String email, String token, Instant now) {
        Long workspaceId = workspace.getId();
        if (consents.countMailsSince(workspaceId, now.minus(Duration.ofHours(1))) >= MAILS_PER_HOUR) {
            throw new RateLimitExceededException("구독 확인 메일이 한 시간 한도에 도달했어요. 잠시 뒤 다시 시도해주세요.");
        }
        if (!consents.claimMailSend(workspaceId, email, now, now.minus(Duration.ofMinutes(RESEND_COOLDOWN_MINUTES)))) {
            return;   // 방금 보낸 주소 — 다시 보내지 않는다(응답은 같다)
        }
        String link = baseUrl + "/api/public/subscribe/confirm?token=" + token;
        String name = escape(workspace.getName());
        String body = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px">
                  <h2 style="margin:0 0 12px">구독을 확인해주세요</h2>
                  <p style="color:#555;line-height:1.7"><b>%s</b>의 메일 수신을 신청하셨습니다.
                     아래 버튼을 눌러 확인하면 구독이 시작됩니다.</p>
                  <p style="margin:24px 0">
                    <a href="%s" style="background:#4f46e5;color:#fff;padding:12px 20px;
                       border-radius:8px;text-decoration:none;font-weight:700">구독 확인하기</a>
                  </p>
                  <p style="color:#999;font-size:12px;line-height:1.6">신청한 적이 없다면 이 메일을 무시하세요 —
                     확인하지 않으면 어떤 메일도 발송되지 않습니다. 링크는 %d일 동안 유효합니다.</p>
                </div>
                """.formatted(name, link, TOKEN_VALID_DAYS);
        try {
            sender.send(email, "[" + workspace.getName() + "] 구독을 확인해주세요", body, null, workspace.getName(), null);
        } catch (Exception e) {
            log.error("구독 확인 메일 발송 실패: workspace={}", workspaceId, e);
        }
    }

    /** 확인 페이지에 보여 줄 내용 — 토큰이 없거나 만료됐으면 empty. */
    public java.util.Optional<ConfirmPreview> previewConfirmation(String token) {
        return usable(token).map(c -> new ConfirmPreview(
                workspaces.findById(c.workspaceId()).map(Workspace::getName).orElse(""),
                c.email(), c.confirmedAt() != null));
    }

    public record ConfirmPreview(String workspaceName, String email, boolean alreadyConfirmed) {
    }

    /**
     * 구독 확정 — 연락처를 만들고(이미 있으면 그대로) 리스트에 넣은 뒤 확정 시각·IP 를 남긴다.
     * 각 단계가 여러 번 실행돼도 결과가 같아, 같은 링크를 다시 눌러도 안전하다.
     *
     * @return 토큰이 없거나 만료됐으면 false
     */
    public boolean confirm(String token, String clientIp) {
        SubscriptionConsentRepository.Consent consent = usable(token).orElse(null);
        if (consent == null) {
            return false;
        }
        Long workspaceId = consent.workspaceId();
        Instant now = Instant.now();
        Contact contact = contacts.findByWorkspaceAndEmail(workspaceId, consent.email()).orElse(null);
        if (contact == null) {
            planLimits.assertContactsAddable(workspaceId, 1);
            Contact fresh = Contact.of(consent.email(), consent.firstName(), consent.lastName(), null);
            fresh.setWorkspaceId(workspaceId);
            // 확인 메일의 링크를 눌러 확정한 동의
            fresh.setConsentSource("API_CONFIRMED");
            fresh.setConsentedAt(now);
            contact = contacts.save(fresh);
        }
        if (consent.listId() != null) {
            Long contactId = contact.getId();
            // 그 사이 리스트가 지워졌으면 연락처만 남긴다
            lists.findById(consent.listId())
                    .filter(l -> workspaceId.equals(l.getWorkspaceId()))
                    .ifPresent(l -> lists.addMember(l.getId(), contactId));
        }
        consents.markConfirmed(token, clientIp, now);
        log.info("구독 확정: workspace={}", workspaceId);
        return true;
    }

    private java.util.Optional<SubscriptionConsentRepository.Consent> usable(String token) {
        if (token == null || token.isBlank() || token.length() > 64) {
            return java.util.Optional.empty();
        }
        Instant oldest = Instant.now().minus(Duration.ofDays(TOKEN_VALID_DAYS));
        return consents.findByToken(token)
                // 이미 확정된 행은 기간과 무관하게 "확인됨"으로 답한다
                .filter(c -> c.confirmedAt() != null || !c.requestedAt().isBefore(oldest));
    }

    // ── 콘솔: 이중 동의 설정과 동의 기록 내보내기 ──────────────────────────────

    /** 이중 동의 사용 여부 — 멤버 누구나 본다. */
    public boolean doubleOptIn() {
        return consents.doubleOptInEnabled(ctx.currentWorkspaceId());
    }

    public void setDoubleOptIn(boolean enabled) {
        requireAdmin();
        consents.setDoubleOptIn(ctx.currentWorkspaceId(), enabled);
    }

    /** 연락처별 동의 기록 CSV (ADMIN) — 동의를 입증해야 할 때 내보내는 자료. */
    public String exportConsentsCsv() {
        requireAdmin();
        StringBuilder csv = new StringBuilder(
                "email,consent_source,consented_at,requested_at,requested_ip,confirmed_at,confirmed_ip\n");
        for (SubscriptionConsentRepository.ExportRow r : consents.export(ctx.currentWorkspaceId())) {
            csv.append(csvCell(r.email())).append(',')
                    .append(csvCell(r.consentSource())).append(',')
                    .append(csvCell(r.consentedAt())).append(',')
                    .append(csvCell(r.requestedAt())).append(',')
                    .append(csvCell(r.requestedIp())).append(',')
                    .append(csvCell(r.confirmedAt())).append(',')
                    .append(csvCell(r.confirmedIp())).append('\n');
        }
        return csv.toString();
    }

    /** CSV 한 칸 — 따옴표로 감싸고, 스프레드시트가 수식으로 읽지 않게 위험한 첫 글자를 막는다. */
    private static String csvCell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
