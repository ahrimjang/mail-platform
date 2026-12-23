package io.github.ahrimjang.mail.api;

import io.github.ahrimjang.mail.common.InviteMemberRequest;
import io.github.ahrimjang.mail.common.InviteView;
import io.github.ahrimjang.mail.core.service.ForbiddenException;
import io.github.ahrimjang.mail.core.service.MemberInviteService;
import io.github.ahrimjang.mail.core.service.RateLimitExceededException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** 멤버 초대와 비활성화 — 전부 ADMIN(서비스가 검사). 초대 수락은 공개 경로(AuthController)에 있다. */
@RestController
@RequestMapping("/api/workspace")
public class MemberController {

    private final MemberInviteService members;

    public MemberController(MemberInviteService members) {
        this.members = members;
    }

    /** 이메일로 초대 — 링크가 메일로 가고, 본인이 비밀번호를 정해 합류한다. */
    @PostMapping("/invites")
    public ResponseEntity<InviteView> invite(@RequestBody InviteMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(members.invite(request));
    }

    /** 대기 중인 초대. */
    @GetMapping("/invites")
    public List<InviteView> pending() {
        return members.pendingInvites();
    }

    /** 초대 취소 — 보낸 링크는 더 이상 쓸 수 없다. */
    @DeleteMapping("/invites/{id}")
    public ResponseEntity<Void> revoke(@PathVariable Long id) {
        members.revokeInvite(id);
        return ResponseEntity.noContent().build();
    }

    /** 멤버 비활성화 — 로그인과 API 접근을 막는다(계정과 기록은 보존). */
    @PostMapping("/users/{id}/deactivate")
    public ResponseEntity<Void> deactivate(@PathVariable Long id) {
        members.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/reactivate")
    public ResponseEntity<Void> reactivate(@PathVariable Long id) {
        members.reactivate(id);
        return ResponseEntity.noContent().build();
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

    /** 멤버 한도·이미 가입된 주소·마지막 관리자 등 — 지금 상태로는 할 수 없는 요청. */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> tooMany(RateLimitExceededException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", e.getMessage()));
    }
}
