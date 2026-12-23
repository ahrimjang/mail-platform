package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 멤버 초대와 비활성화 저장소 포트. */
public interface MemberAccessRepository {

    // ── 초대 ─────────────────────────────────────────────────────────────

    record Invite(Long id, Long workspaceId, String email, String role, String invitedBy,
                  Instant createdAt, Instant expiresAt, Instant acceptedAt) {

        public boolean usable(Instant now) {
            return acceptedAt == null && expiresAt.isAfter(now);
        }
    }

    /** 초대를 기록한다 — 같은 주소를 다시 초대하면 새 토큰·새 기한으로 덮어쓴다(옛 링크는 죽는다). */
    void saveInvite(Long workspaceId, String email, String role, String token, String invitedBy,
                    Instant now, Instant expiresAt);

    Optional<Invite> findInviteByToken(String token);

    /** 수락 claim — 아직 수락되지 않았고 기한이 남았을 때만. 워크스페이스가 여럿이어도 한 번만 이긴다. */
    boolean markInviteAccepted(String token, Instant now);

    /** 아직 살아 있는(미수락·미만료) 초대 — 최근 것부터. */
    List<Invite> findPendingInvites(Long workspaceId, Instant now);

    long countPendingInvites(Long workspaceId, Instant now);

    /** {@code since} 이후 이 워크스페이스가 보낸 초대 수 — 시간당 상한 판정. */
    long countInvitesSince(Long workspaceId, Instant since);

    /** 초대 취소 — 내 워크스페이스의 미수락 초대만. */
    boolean deleteInvite(Long workspaceId, Long inviteId);

    // ── 비활성화 ──────────────────────────────────────────────────────────

    void deactivate(Long userId, Long workspaceId, String email, String by, Instant now);

    void reactivate(Long userId, Long workspaceId);

    /** 비활성화된 계정의 이메일 전부 — 인증 필터가 쓰는 차단 목록의 원본. */
    Set<String> deactivatedEmails();

    /** 이 워크스페이스의 비활성 멤버 id. */
    Set<Long> deactivatedUserIds(Long workspaceId);
}
