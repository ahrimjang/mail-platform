package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.ApprovalListView;
import io.github.ahrimjang.mail.common.ApprovalView;
import io.github.ahrimjang.mail.core.service.ApprovalService;
import io.github.ahrimjang.mail.core.service.ForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

/** 콘솔의 승인 대기함 — 목록·건수·버리기·다시 대기로·알림 설정. 발송은 작성 화면(기존 경로)에서 한다. */
@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

    private final ApprovalService approvals;

    public ApprovalController(ApprovalService approvals) {
        this.approvals = approvals;
    }

    @GetMapping
    public ApprovalListView list() {
        return approvals.list();
    }

    @GetMapping("/count")
    public Map<String, Long> count() {
        return Map.of("pending", approvals.pendingCount());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> discard(@PathVariable Long id) {
        approvals.discard(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/renew")
    public ApprovalView renew(@PathVariable Long id) {
        return approvals.renew(id);
    }

    @PutMapping("/settings")
    public ApprovalListView settings(@RequestBody Map<String, Boolean> body) {
        return approvals.updateNotifyEmail(Boolean.TRUE.equals(body.get("notifyEmail")));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Map<String, String>> forbidden(ForbiddenException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "초안을 찾을 수 없습니다."));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
