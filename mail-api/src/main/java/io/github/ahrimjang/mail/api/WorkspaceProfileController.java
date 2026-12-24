package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.WorkspaceProfileView;
import io.github.ahrimjang.mail.common.WorkspacePurposeRequest;
import io.github.ahrimjang.mail.core.service.ForbiddenException;
import io.github.ahrimjang.mail.core.service.WorkspaceProfileService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 워크스페이스 주 용도 — 조회는 멤버 누구나(대시보드의 시작 안내), 저장은 ADMIN. */
@RestController
@RequestMapping("/api/workspace/profile")
public class WorkspaceProfileController {

    private final WorkspaceProfileService profiles;

    public WorkspaceProfileController(WorkspaceProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    public WorkspaceProfileView current() {
        return profiles.current();
    }

    @PutMapping
    public WorkspaceProfileView update(@RequestBody WorkspacePurposeRequest request) {
        return profiles.update(request.purpose());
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
