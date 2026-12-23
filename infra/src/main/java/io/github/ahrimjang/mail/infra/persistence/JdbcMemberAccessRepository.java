package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.MemberAccessRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 어댑터: 멤버 초대·비활성화. 수락은 조건부 UPDATE 한 문장이 claim 이다. */
@Component
public class JdbcMemberAccessRepository implements MemberAccessRepository {

    private static final String INVITE_COLUMNS =
            "id, workspace_id, email, role, invited_by, created_at, expires_at, accepted_at";

    private static final RowMapper<Invite> INVITE = (rs, i) -> new Invite(
            rs.getLong("id"), rs.getLong("workspace_id"), rs.getString("email"), rs.getString("role"),
            rs.getString("invited_by"), rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("expires_at").toInstant(),
            rs.getTimestamp("accepted_at") == null ? null : rs.getTimestamp("accepted_at").toInstant());

    private final JdbcTemplate jdbc;

    public JdbcMemberAccessRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void saveInvite(Long workspaceId, String email, String role, String token, String invitedBy,
                           Instant now, Instant expiresAt) {
        jdbc.update("""
                insert into workspace_invites (workspace_id, email, role, token, invited_by, created_at, expires_at)
                values (?, ?, ?, ?, ?, ?, ?)
                on conflict (workspace_id, email) do update
                   set role = excluded.role, token = excluded.token, invited_by = excluded.invited_by,
                       created_at = excluded.created_at, expires_at = excluded.expires_at, accepted_at = null
                """, workspaceId, email, role, token, invitedBy, Timestamp.from(now), Timestamp.from(expiresAt));
    }

    @Override
    public Optional<Invite> findInviteByToken(String token) {
        return jdbc.query("select " + INVITE_COLUMNS + " from workspace_invites where token = ?", INVITE, token)
                .stream().findFirst();
    }

    @Override
    public boolean markInviteAccepted(String token, Instant now) {
        return jdbc.update("""
                update workspace_invites set accepted_at = ?
                 where token = ? and accepted_at is null and expires_at > ?
                """, Timestamp.from(now), token, Timestamp.from(now)) == 1;
    }

    @Override
    public List<Invite> findPendingInvites(Long workspaceId, Instant now) {
        return jdbc.query("select " + INVITE_COLUMNS + """
                  from workspace_invites
                 where workspace_id = ? and accepted_at is null and expires_at > ?
                 order by created_at desc
                """, INVITE, workspaceId, Timestamp.from(now));
    }

    @Override
    public long countPendingInvites(Long workspaceId, Instant now) {
        Long n = jdbc.queryForObject("""
                select count(*) from workspace_invites
                 where workspace_id = ? and accepted_at is null and expires_at > ?
                """, Long.class, workspaceId, Timestamp.from(now));
        return n == null ? 0 : n;
    }

    @Override
    public long countInvitesSince(Long workspaceId, Instant since) {
        Long n = jdbc.queryForObject(
                "select count(*) from workspace_invites where workspace_id = ? and created_at >= ?",
                Long.class, workspaceId, Timestamp.from(since));
        return n == null ? 0 : n;
    }

    @Override
    public boolean deleteInvite(Long workspaceId, Long inviteId) {
        return jdbc.update(
                "delete from workspace_invites where id = ? and workspace_id = ? and accepted_at is null",
                inviteId, workspaceId) == 1;
    }

    @Override
    public void deactivate(Long userId, Long workspaceId, String email, String by, Instant now) {
        jdbc.update("""
                insert into deactivated_members (user_id, workspace_id, email, deactivated_by, deactivated_at)
                values (?, ?, ?, ?, ?)
                on conflict (user_id) do nothing
                """, userId, workspaceId, email, by, Timestamp.from(now));
    }

    @Override
    public void reactivate(Long userId, Long workspaceId) {
        jdbc.update("delete from deactivated_members where user_id = ? and workspace_id = ?", userId, workspaceId);
    }

    @Override
    public Set<String> deactivatedEmails() {
        return new HashSet<>(jdbc.queryForList("select email from deactivated_members", String.class));
    }

    @Override
    public Set<Long> deactivatedUserIds(Long workspaceId) {
        return new HashSet<>(jdbc.queryForList(
                "select user_id from deactivated_members where workspace_id = ?", Long.class, workspaceId));
    }
}
