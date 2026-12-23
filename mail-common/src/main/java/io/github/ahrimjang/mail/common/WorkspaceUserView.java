package io.github.ahrimjang.mail.common;

import java.time.Instant;

/** One member of a workspace, for the admin console's user management. */
public record WorkspaceUserView(
        Long id,
        String email,
        String displayName,
        String role,
        Instant createdAt,
        boolean deactivated   // 비활성화된 멤버 — 로그인과 API 접근이 막혀 있다(기록은 보존)
) {
    /** 비활성 여부를 따지지 않는 조회 경로용 — 활성으로 둔다. */
    public WorkspaceUserView(Long id, String email, String displayName, String role, Instant createdAt) {
        this(id, email, displayName, role, createdAt, false);
    }
}
