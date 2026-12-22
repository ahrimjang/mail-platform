package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.AdSettingsView;
import io.github.ahrimjang.mail.core.service.AdvertisingService;
import io.github.ahrimjang.mail.core.service.ForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 광고성 정보 표기 설정 — 조회는 멤버 누구나(캠페인 작성 화면의 기본값), 저장은 ADMIN. */
@RestController
@RequestMapping("/api/workspace/ad-settings")
public class AdSettingsController {

    private final AdvertisingService advertising;

    public AdSettingsController(AdvertisingService advertising) {
        this.advertising = advertising;
    }

    @GetMapping
    public AdSettingsView current() {
        return advertising.current();
    }

    @PutMapping
    public AdSettingsView update(@RequestBody AdSettingsView request) {
        return advertising.update(request);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Map<String, String>> forbidden(ForbiddenException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
