package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.WorkspaceClosureRequest;
import io.github.ahrimjang.mail.common.WorkspaceClosureView;
import io.github.ahrimjang.mail.core.service.ForbiddenException;
import io.github.ahrimjang.mail.core.service.WorkspaceClosureService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 워크스페이스 탈퇴(삭제) 신청 — 상태 조회는 멤버 누구나, 신청·취소는 ADMIN. */
@RestController
@RequestMapping("/api/workspace/closure")
public class WorkspaceClosureController {

    private final WorkspaceClosureService closures;

    public WorkspaceClosureController(WorkspaceClosureService closures) {
        this.closures = closures;
    }

    @GetMapping
    public WorkspaceClosureView status() {
        return closures.status();
    }

    @PostMapping
    public WorkspaceClosureView request(@RequestBody WorkspaceClosureRequest request) {
        return closures.request(request.confirmName(), request.acknowledgeNoRefund());
    }

    @DeleteMapping
    public WorkspaceClosureView cancel() {
        return closures.cancel();
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Map<String, String>> forbidden(ForbiddenException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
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
