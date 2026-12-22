package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.core.service.ForbiddenException;
import io.github.ahrimjang.mail.core.service.PublicSubscriptionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 구독 연동 설정(이중 동의)과 연락처별 동의 기록 내보내기 — 저장·내보내기는 ADMIN. */
@RestController
@RequestMapping("/api/workspace")
public class SubscriptionSettingsController {

    private final PublicSubscriptionService subscriptions;

    public SubscriptionSettingsController(PublicSubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    @GetMapping("/subscription-settings")
    public Map<String, Boolean> current() {
        return Map.of("doubleOptIn", subscriptions.doubleOptIn());
    }

    @PutMapping("/subscription-settings")
    public Map<String, Boolean> update(@RequestBody Map<String, Boolean> request) {
        subscriptions.setDoubleOptIn(Boolean.TRUE.equals(request.get("doubleOptIn")));
        return current();
    }

    /** 동의 기록 CSV — 엑셀이 한글을 바로 읽도록 UTF-8 BOM 을 붙인다. */
    @GetMapping(value = "/consents.csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<byte[]> exportConsents() {
        byte[] body = ("\uFEFF" + subscriptions.exportConsentsCsv()).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"consents.csv\"")
                .header("Cache-Control", "no-store")
                .body(body);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Map<String, String>> forbidden(ForbiddenException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }
}
