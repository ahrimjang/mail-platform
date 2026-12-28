package io.github.ahrimjang.mail.api.auth;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Adapter: resolves the acting user's workspace and role from the request's
 * security context (populated by {@link JwtAuthFilter}). The JWT keeps only
 * the email subject — workspace/role come fresh from the DB on each call, so
 * a role change takes effect without re-issuing tokens.
 */
@Component
public class SecurityWorkspaceContext implements WorkspaceContext {

    private final UserRepository users;

    public SecurityWorkspaceContext(UserRepository users) {
        this.users = users;
    }

    /** API 키로 들어온 요청이면 그 키 — 키는 자기 워크스페이스만 보고, 관리자·운영자 권한은 얻지 못한다. */
    private static io.github.ahrimjang.mail.core.service.ApiKeyService.Principal apiKey() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof io.github.ahrimjang.mail.core.service.ApiKeyService.Principal p
                ? p : null;
    }

    @Override
    public Long currentWorkspaceId() {
        var key = apiKey();
        return key != null ? key.workspaceId() : currentUser().getWorkspaceId();
    }

    @Override
    public boolean isAdmin() {
        return apiKey() == null && "ADMIN".equals(currentUser().getRole());
    }

    @Override
    public String currentUserEmail() {
        var key = apiKey();
        if (key != null) {
            // 키에는 사람이 없다 — 키를 발급한 사람을 행위자로 본다(테스트 발송의 수신자가 된다)
            return key.ownerUserId() == null ? null : users.findById(key.ownerUserId())
                    .filter(u -> key.workspaceId().equals(u.getWorkspaceId()))
                    .map(User::getEmail)
                    .orElseThrow(() -> new IllegalStateException("이 키를 발급한 계정이 더 이상 없습니다. 새 키를 발급해 주세요."));
        }
        return authenticatedEmail();
    }

    @Override
    public boolean isPlatformOperator() {
        if (apiKey() != null) {
            return false;   // 키로는 절대 운영자 권한을 얻지 않는다
        }
        // 역할과 마찬가지로 매 호출 DB 에서 — 권한 회수가 토큰 만료를 기다리지 않는다
        return currentUser().isPlatformOperator();
    }

    @Override
    public String loginMethod() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            throw new IllegalStateException("no authenticated request context");
        }
        return auth.getDetails() instanceof String method ? method : null;
    }

    private User currentUser() {
        String email = currentUserEmail();
        if (email == null) {
            throw new IllegalStateException("이 키로는 할 수 없는 작업입니다. 관리 화면에서 새 키를 발급해 주세요.");
        }
        return users.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("authenticated user no longer exists"));
    }

    private String authenticatedEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getPrincipal() == null) {
            throw new IllegalStateException("no authenticated request context");
        }
        return String.valueOf(auth.getPrincipal());
    }
}
