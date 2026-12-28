package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.ApprovalView;
import io.github.ahrimjang.mail.common.CampaignDraftView;
import io.github.ahrimjang.mail.common.CampaignView;
import io.github.ahrimjang.mail.common.ContactListView;
import io.github.ahrimjang.mail.common.EmailDraftView;
import io.github.ahrimjang.mail.common.SaveEmailDraftRequest;
import io.github.ahrimjang.mail.common.SendingPreflightView;
import io.github.ahrimjang.mail.common.TestSendRequest;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.service.ApiKeyService;
import io.github.ahrimjang.mail.core.service.ApiRateLimiter;
import io.github.ahrimjang.mail.core.service.ApiScopeDeniedException;
import io.github.ahrimjang.mail.core.service.ApprovalService;
import io.github.ahrimjang.mail.core.service.CampaignService;
import io.github.ahrimjang.mail.core.service.ContactListService;
import io.github.ahrimjang.mail.core.service.EmailDraftService;
import io.github.ahrimjang.mail.core.service.MarkdownRenderer;
import io.github.ahrimjang.mail.core.service.PlanLimitExceededException;
import io.github.ahrimjang.mail.core.service.RateLimitExceededException;
import io.github.ahrimjang.mail.core.service.SendingPreflightService;
import io.github.ahrimjang.mail.core.service.TestSendService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/**
 * API 키로 쓰는 공개 API — 조회, 메일 초안, 캠페인 초안(승인 대기함), 테스트 발송.
 *
 * <p><b>이 API 로는 실제 발송이 되지 않는다.</b> 캠페인 초안은 승인 대기함에 올라가고, 사람이 콘솔에서 확인하고
 * 발송한다. 테스트 발송은 키 발급자의 가입 주소로만 간다. 전부 기존 서비스에 위임하므로 테넌트 격리와
 * 본문 검사가 콘솔과 같다. 인증은 {@code ApiKeyAuthFilter}, 권한 범위는 여기서 엔드포인트마다 확인한다.
 */
@RestController
@RequestMapping("/api/public/v1")
public class PublicApiV1Controller {

    private static final int CAMPAIGN_LIST_LIMIT = 50;

    private final ApiKeyService apiKeys;
    private final ApiRateLimiter rateLimiter;
    private final SendingPreflightService preflight;
    private final ContactListService lists;
    private final EmailDraftService emails;
    private final CampaignService campaigns;
    private final ApprovalService approvals;
    private final TestSendService testSend;
    private final WorkspaceContext ctx;

    public PublicApiV1Controller(ApiKeyService apiKeys, ApiRateLimiter rateLimiter, SendingPreflightService preflight,
                                 ContactListService lists, EmailDraftService emails, CampaignService campaigns,
                                 ApprovalService approvals, TestSendService testSend, WorkspaceContext ctx) {
        this.apiKeys = apiKeys;
        this.rateLimiter = rateLimiter;
        this.preflight = preflight;
        this.lists = lists;
        this.emails = emails;
        this.campaigns = campaigns;
        this.approvals = approvals;
        this.testSend = testSend;
        this.ctx = ctx;
    }

    public record EmailRequest(String name, String subject, String markdown, String html) {
    }

    public record CampaignDraftRequest(Long emailId, Long listId, String name) {
    }

    @GetMapping("/account")
    public Map<String, Object> account() {
        return call(ApiKeyService.READ, "get_account", null, () -> {
            SendingPreflightView p = preflight.current();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("plan", p.plan());
            body.put("monthlySendLimit", p.monthlySendLimit());
            body.put("monthlySent", p.monthlySent());
            body.put("monthlyRemaining", p.monthlySendLimit() == null ? null
                    : Math.max(0, p.monthlySendLimit() - p.monthlySent()));
            body.put("emailVerified", p.emailVerified());
            body.put("suspended", p.suspended());
            body.put("warmupActive", p.warmupActive());
            body.put("warmupBatchLimit", p.warmupBatchLimit());
            body.put("canSend", p.emailVerified() && !p.suspended());
            return body;
        });
    }

    @GetMapping("/lists")
    public List<Map<String, Object>> lists() {
        return call(ApiKeyService.READ, "list_lists", null, () -> lists.list().stream()
                .map(l -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", l.id());
                    row.put("name", l.name());
                    row.put("subscribers", l.memberCount());
                    return row;
                }).toList());
    }

    @PostMapping("/emails")
    public ResponseEntity<Map<String, Object>> createEmail(@RequestBody EmailRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(call(ApiKeyService.DRAFT, "create_email_draft",
                request.subject(), () -> {
                    boolean hasMarkdown = request.markdown() != null && !request.markdown().isBlank();
                    boolean hasHtml = request.html() != null && !request.html().isBlank();
                    if (hasMarkdown == hasHtml) {
                        throw new IllegalArgumentException("본문은 markdown 또는 html 중 하나만 보내 주세요.");
                    }
                    String html = hasMarkdown ? MarkdownRenderer.toHtml(request.markdown()) : request.html();
                    EmailDraftView saved = emails.create(
                            new SaveEmailDraftRequest(request.name(), request.subject(), html, null));
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("id", saved.id());
                    body.put("name", saved.name());
                    body.put("subject", saved.subject());
                    body.put("warnings", saved.warnings() == null ? List.of() : saved.warnings());
                    return body;
                }));
    }

    @PostMapping("/campaign-drafts")
    public ResponseEntity<Map<String, Object>> createCampaignDraft(@RequestBody CampaignDraftRequest request) {
        ApiKeyService.Principal key = principal();
        return ResponseEntity.status(HttpStatus.CREATED).body(call(ApiKeyService.DRAFT, "create_campaign_draft",
                request.emailId() + ":" + request.listId(), () -> {
                    ApprovalView v = approvals.submit(request.emailId(), request.listId(), request.name(),
                            "API", key.keyId(), key.keyName());
                    SendingPreflightView p = preflight.current();
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("id", v.campaignId());
                    body.put("status", "PENDING_APPROVAL");
                    body.put("title", v.title());
                    body.put("list", v.listName());
                    body.put("recipients", v.recipients());
                    body.put("expiresAt", v.expiresAt());
                    // 사람이 발송을 누를 때 걸릴 수 있는 것들을 미리 알려 준다(여기서 막지는 않는다)
                    body.put("checks", checks(p, v.recipients()));
                    body.put("note", "아직 발송되지 않았습니다. 콘솔의 승인 대기함에서 사람이 확인하고 발송합니다.");
                    return body;
                }));
    }

    @PostMapping("/campaign-drafts/{id}/test")
    public Map<String, Object> testCampaignDraft(@PathVariable Long id) {
        ApiKeyService.Principal key = principal();
        return call(ApiKeyService.DRAFT, "send_test", String.valueOf(id), () -> {
            CampaignDraftView draft = campaigns.draft(id);
            rateLimiter.acquireTestSend(key.keyId());
            // 수신자는 키 발급자의 가입 주소로 고정 — 요청으로 바꿀 수 없다
            String recipient = testSend.send(new TestSendRequest(ctx.currentUserEmail(), draft.subject(), draft.body(),
                    null, draft.senderName(), draft.senderEmail()));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sentTo", recipient);
            return body;
        });
    }

    @GetMapping("/campaigns")
    public List<Map<String, Object>> campaigns() {
        return call(ApiKeyService.READ, "list_campaigns", null, () -> campaigns.list().stream()
                .limit(CAMPAIGN_LIST_LIMIT).map(PublicApiV1Controller::campaignRow).toList());
    }

    @GetMapping("/campaigns/{id}")
    public Map<String, Object> campaign(@PathVariable Long id) {
        return call(ApiKeyService.READ, "get_campaign", String.valueOf(id), () -> campaignRow(campaigns.get(id)));
    }

    private static Map<String, Object> campaignRow(CampaignView c) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", c.id());
        row.put("name", c.name());
        row.put("subject", c.subject());
        row.put("status", c.status());
        row.put("total", c.total());
        row.put("sent", c.sent());
        row.put("failed", c.failed());
        row.put("opened", c.opened());
        row.put("clicked", c.clicked());
        row.put("createdAt", c.createdAt());
        return row;
    }

    private static List<String> checks(SendingPreflightView p, long recipients) {
        List<String> notes = new java.util.ArrayList<>();
        if (!p.emailVerified()) {
            notes.add("가입 이메일 인증이 끝나지 않아 발송할 수 없습니다.");
        }
        if (p.suspended()) {
            notes.add("발송이 정지된 워크스페이스입니다.");
        }
        if (p.warmupActive() && p.warmupBatchLimit() != null && recipients > p.warmupBatchLimit()) {
            notes.add("워밍업 중이라 한 번에 " + p.warmupBatchLimit() + "명까지만 보낼 수 있습니다. 대상이 " + recipients + "명입니다.");
        }
        if (p.monthlySendLimit() != null && p.monthlySent() + recipients > p.monthlySendLimit()) {
            notes.add("이번 달 남은 발송량(" + Math.max(0, p.monthlySendLimit() - p.monthlySent()) + "통)보다 대상이 많습니다.");
        }
        return notes;
    }

    /** 권한 확인 → 실행 → 호출 기록(결과와 함께). 인자 원문은 남기지 않는다(해시). */
    private <T> T call(String scope, String action, String argsSource, Supplier<T> body) {
        ApiKeyService.Principal key = principal();
        try {
            apiKeys.requireScope(key, scope);
            T result = body.get();
            apiKeys.recordCall(key, action, argsSource, "OK", null);
            return result;
        } catch (RuntimeException e) {
            apiKeys.recordCall(key, action, argsSource, "REJECTED", null);
            throw e;
        }
    }

    private static ApiKeyService.Principal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof ApiKeyService.Principal p) {
            return p;
        }
        throw new io.github.ahrimjang.mail.core.service.InvalidApiKeyException();
    }

    @ExceptionHandler(io.github.ahrimjang.mail.core.service.InvalidApiKeyException.class)
    public ResponseEntity<Map<String, String>> unauthorized(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(ApiScopeDeniedException.class)
    public ResponseEntity<Map<String, String>> forbidden(ApiScopeDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "찾을 수 없습니다."));
    }

    @ExceptionHandler({IllegalStateException.class, PlanLimitExceededException.class})
    public ResponseEntity<Map<String, String>> conflict(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> tooMany(RateLimitExceededException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", e.getMessage()));
    }
}
