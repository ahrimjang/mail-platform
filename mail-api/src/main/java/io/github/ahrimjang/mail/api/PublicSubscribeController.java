package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.SubscribeRequest;
import io.github.ahrimjang.mail.core.service.InvalidApiKeyException;
import io.github.ahrimjang.mail.core.service.PlanLimitExceededException;
import io.github.ahrimjang.mail.core.service.PublicSubscriptionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * 외부 구독 신청 공개 API — 고객 사이트의 구독 폼이 호출한다.
 * 인증은 X-Api-Key 헤더(워크스페이스 API 키, 관리 페이지에서 발급).
 *
 * <pre>curl -X POST https://.../api/public/subscribe \
 *   -H "X-Api-Key: opk_..." -H "Content-Type: application/json" \
 *   -d '{"email":"reader@example.com","firstName":"길동","listId":1}'</pre>
 */
@RestController
@RequestMapping("/api/public")
public class PublicSubscribeController {

    private final PublicSubscriptionService subscriptions;

    public PublicSubscribeController(PublicSubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    /**
     * 201 = 신규 등록, 200 = 이미 등록된 주소(리스트 가입만 보장 — 멱등),
     * 202 = 확인 메일을 보냈고 수신자의 확인을 기다린다(이중 동의를 켠 워크스페이스).
     */
    @PostMapping("/subscribe")
    public ResponseEntity<Map<String, Boolean>> subscribe(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
            @RequestBody SubscribeRequest request,
            jakarta.servlet.http.HttpServletRequest http) {
        PublicSubscriptionService.Outcome outcome = subscriptions.subscribe(apiKey, request, clientIp(http));
        return switch (outcome) {
            case CREATED -> ResponseEntity.status(HttpStatus.CREATED).body(Map.of("created", true, "pending", false));
            case EXISTING -> ResponseEntity.ok(Map.of("created", false, "pending", false));
            case PENDING_CONFIRMATION -> ResponseEntity.accepted().body(Map.of("created", false, "pending", true));
        };
    }

    /**
     * 확인 메일의 링크가 여는 페이지. 여기서는 확정하지 않고 버튼만 보여 준다 — 메일 보안 장비가
     * 링크를 미리 열어 보는 것만으로 구독이 확정되면 안 되기 때문이다. 확정은 아래 POST.
     */
    @org.springframework.web.bind.annotation.GetMapping(value = "/subscribe/confirm", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> confirmPage(@org.springframework.web.bind.annotation.RequestParam(required = false) String token) {
        var preview = subscriptions.previewConfirmation(token).orElse(null);
        if (preview == null) {
            return page(HttpStatus.NOT_FOUND, "링크가 만료됐거나 올바르지 않아요",
                    "구독 확인 링크를 찾을 수 없습니다. 구독을 다시 신청해주세요.", null);
        }
        if (preview.alreadyConfirmed()) {
            return page(HttpStatus.OK, "이미 확인된 구독이에요",
                    escape(preview.workspaceName()) + "의 메일 수신이 확인돼 있습니다.", null);
        }
        return page(HttpStatus.OK, "구독을 확인할까요?",
                "<b>" + escape(preview.workspaceName()) + "</b>의 메일을 <b>" + escape(preview.email())
                        + "</b> 주소로 받습니다.", token);
    }

    /** 구독 확정 — 확인 페이지의 버튼이 보낸다. */
    @PostMapping(value = "/subscribe/confirm", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> confirm(@org.springframework.web.bind.annotation.RequestParam(required = false) String token,
                                          jakarta.servlet.http.HttpServletRequest http) {
        try {
            if (!subscriptions.confirm(token, clientIp(http))) {
                return page(HttpStatus.NOT_FOUND, "링크가 만료됐거나 올바르지 않아요",
                        "구독 확인 링크를 찾을 수 없습니다. 구독을 다시 신청해주세요.", null);
            }
        } catch (PlanLimitExceededException e) {
            return page(HttpStatus.CONFLICT, "지금은 구독을 완료할 수 없어요",
                    "발송자 쪽 사정으로 구독을 등록하지 못했습니다. 잠시 뒤 다시 시도해주세요.", null);
        }
        return page(HttpStatus.OK, "구독이 확인됐어요", "이제부터 메일을 받아보실 수 있습니다. 이 창은 닫아도 됩니다.", null);
    }

    /** 수신자에게 보이는 최소한의 안내 페이지 — 스크립트·외부 자원 없이 한 장. */
    private static ResponseEntity<String> page(HttpStatus status, String title, String messageHtml, String confirmToken) {
        String form = confirmToken == null ? "" : """
                <form method="post" action="/api/public/subscribe/confirm">
                  <input type="hidden" name="token" value="%s">
                  <button type="submit" style="background:#4f46e5;color:#fff;border:0;padding:12px 22px;
                          border-radius:8px;font-size:15px;font-weight:700;cursor:pointer">구독 확인하기</button>
                </form>
                """.formatted(escape(confirmToken));
        String html = """
                <!doctype html>
                <html lang="ko"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex,nofollow"><title>%s</title></head>
                <body style="font-family:sans-serif;background:#f8fafc;margin:0;padding:48px 16px">
                  <div style="max-width:440px;margin:0 auto;background:#fff;border:1px solid #e5e7eb;
                              border-radius:12px;padding:32px;text-align:center">
                    <h1 style="font-size:20px;margin:0 0 12px">%s</h1>
                    <p style="color:#555;line-height:1.7;margin:0 0 24px">%s</p>
                    %s
                  </div>
                </body></html>
                """.formatted(escape(title), escape(title), messageHtml, form);
        return ResponseEntity.status(status)
                .header("Cache-Control", "no-store")
                .header("Referrer-Policy", "no-referrer")
                .body(html);
    }

    /** 신청자의 IP — Cloudflare 뒤에서는 CF-Connecting-IP 가 진짜 클라이언트다. */
    private static String clientIp(jakarta.servlet.http.HttpServletRequest http) {
        String ip = http.getHeader("CF-Connecting-IP");
        if (ip == null || ip.isBlank()) {
            String forwarded = http.getHeader("X-Forwarded-For");
            ip = forwarded == null || forwarded.isBlank() ? http.getRemoteAddr() : forwarded.split(",")[0].trim();
        }
        return ip == null ? null : (ip.length() > 64 ? ip.substring(0, 64) : ip);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** 확인 메일의 시간당 한도 — 잠시 뒤 다시 시도하면 되는 거부. */
    @ExceptionHandler(io.github.ahrimjang.mail.core.service.RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> tooMany(io.github.ahrimjang.mail.core.service.RateLimitExceededException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(InvalidApiKeyException.class)
    public ResponseEntity<Map<String, String>> unauthorized(InvalidApiKeyException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(PlanLimitExceededException.class)
    public ResponseEntity<Map<String, String>> planLimit(PlanLimitExceededException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
