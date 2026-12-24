package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.CreateWorkspaceUserRequest;
import io.github.ahrimjang.mail.common.UpdateUserRoleRequest;
import io.github.ahrimjang.mail.common.UpdateWorkspaceRequest;
import io.github.ahrimjang.mail.common.WorkspaceUserView;
import io.github.ahrimjang.mail.common.WorkspaceView;
import io.github.ahrimjang.mail.core.service.ForbiddenException;
import io.github.ahrimjang.mail.core.service.WorkspaceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * The tenant admin console: workspace settings (rename, BYO connector
 * selection) and member management. Mutations require the ADMIN role.
 */
@RestController
@RequestMapping("/api/workspace")
public class WorkspaceController {

    private final WorkspaceService workspace;
    private final io.github.ahrimjang.mail.core.service.UsageSnapshotService usageSnapshots;
    private final io.github.ahrimjang.mail.core.service.PublicSubscriptionService subscriptions;
    private final io.github.ahrimjang.mail.core.service.ApiKeyService apiKeys;

    public WorkspaceController(WorkspaceService workspace,
                               io.github.ahrimjang.mail.core.service.UsageSnapshotService usageSnapshots,
                               io.github.ahrimjang.mail.core.service.PublicSubscriptionService subscriptions,
                               io.github.ahrimjang.mail.core.service.ApiKeyService apiKeys) {
        this.apiKeys = apiKeys;
        this.workspace = workspace;
        this.usageSnapshots = usageSnapshots;
        this.subscriptions = subscriptions;
    }

    /**
     * 예전 화면용 주소 — 키 전체는 더 이상 다시 보여 주지 않는다(항상 null).
     * 키 목록은 {@code /api/workspace/api-keys} 가 맡는다.
     */
    @GetMapping("/api-key")
    public java.util.Map<String, String> apiKey() {
        java.util.Map<String, String> body = new java.util.HashMap<>();
        body.put("apiKey", null);
        return body;
    }

    /** 예전 화면용 주소 — "구독" 권한의 새 키를 하나 발급한다(기존 키는 폐기하지 않는다). */
    @PostMapping("/api-key")
    public java.util.Map<String, String> issueApiKey() {
        return java.util.Map.of("apiKey", apiKeys.issue("구독 키", java.util.List.of("subscribe")).key());
    }

    /** 월 마감 청구 이력 — 마감 시점에 고정된 사용량/플랜/청구액 (ADMIN). */
    @GetMapping("/usage-history")
    public List<io.github.ahrimjang.mail.common.UsageSnapshotView> usageHistory() {
        return usageSnapshots.history();
    }

    /** The acting user's workspace (any member). */
    @GetMapping
    public WorkspaceView current() {
        return workspace.current();
    }

    /** Rename / change providers (ADMIN). */
    @PutMapping
    public WorkspaceView update(@RequestBody UpdateWorkspaceRequest request) {
        return workspace.update(request);
    }

    /** Members of this workspace (ADMIN). */
    @GetMapping("/users")
    public List<WorkspaceUserView> members() {
        return workspace.members();
    }

    /** Create a member account (ADMIN). */
    @PostMapping("/users")
    public ResponseEntity<WorkspaceUserView> addMember(@RequestBody CreateWorkspaceUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(workspace.addMember(request));
    }

    /** Change a member's role (ADMIN). */
    @PutMapping("/users/{id}/role")
    public WorkspaceUserView changeRole(@PathVariable Long id, @RequestBody UpdateUserRoleRequest request) {
        return workspace.changeRole(id, request);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Map<String, String>> forbidden(ForbiddenException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
