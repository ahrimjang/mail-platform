package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.PasswordChangeRequest;
import io.github.ahrimjang.mail.core.service.PasswordChangeService;
import io.github.ahrimjang.mail.core.service.TooManyLoginAttemptsException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 로그인한 본인 계정 — 비밀번호 변경. 역할과 무관하게 누구나 자기 것만 다룬다. */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final PasswordChangeService passwords;

    public AccountController(PasswordChangeService passwords) {
        this.passwords = passwords;
    }

    /** 비밀번호가 있는 계정인가 — 구글 로그인 전용 계정에는 화면이 변경 메뉴를 숨긴다. */
    @GetMapping("/password")
    public Map<String, Boolean> passwordStatus() {
        return Map.of("hasPassword", passwords.hasPassword());
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@RequestBody PasswordChangeRequest request, HttpServletRequest http) {
        passwords.change(request.currentPassword(), request.newPassword(), clientIp(http));
        return ResponseEntity.noContent().build();
    }

    private static String clientIp(HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return http.getRemoteAddr();
    }

    @ExceptionHandler(TooManyLoginAttemptsException.class)
    public ResponseEntity<Map<String, String>> tooManyAttempts(TooManyLoginAttemptsException e) {
        long minutes = Math.max(1, (e.getRetryAfterSeconds() + 59) / 60);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", String.valueOf(e.getRetryAfterSeconds()))
                .body(Map.of("error", "시도가 너무 많습니다. 약 " + minutes + "분 후 다시 시도하세요."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(java.util.NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(java.util.NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }
}
