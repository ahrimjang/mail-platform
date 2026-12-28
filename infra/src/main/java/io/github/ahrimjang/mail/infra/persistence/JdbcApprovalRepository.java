package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.common.ApprovalView;
import io.github.ahrimjang.mail.core.port.ApprovalRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 어댑터: 승인 대기함. 초안(campaigns 의 DRAFT 행)과 묶어 읽는다 — 초안이 사라지면 목록에서도 빠진다. */
@Component
public class JdbcApprovalRepository implements ApprovalRepository {

    private static final String OPEN = """
            select a.id, a.campaign_id, coalesce(nullif(c.name, ''), c.subject) as title, c.subject,
                   c.list_id, l.name as list_name,
                   (select count(*) from list_memberships m where m.list_id = c.list_id) as recipients,
                   a.source, a.key_name, a.created_at, a.expires_at
              from approval_requests a
              join campaigns c on c.id = a.campaign_id and c.status = 'DRAFT'
              left join contact_lists l on l.id = c.list_id
             where a.workspace_id = ? and a.discarded_at is null
            """;

    private final JdbcTemplate jdbc;

    public JdbcApprovalRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static RowMapper<ApprovalView> mapper(Instant now) {
        return (rs, i) -> {
            Instant expiresAt = rs.getTimestamp("expires_at").toInstant();
            return new ApprovalView(rs.getLong("id"), rs.getLong("campaign_id"), rs.getString("title"),
                    rs.getString("subject"), (Long) rs.getObject("list_id"), rs.getString("list_name"),
                    rs.getLong("recipients"), rs.getString("source"), rs.getString("key_name"),
                    rs.getTimestamp("created_at").toInstant(), expiresAt, !expiresAt.isAfter(now));
        };
    }

    @Override
    public Long insert(Long workspaceId, Long campaignId, Long apiKeyId, String source, String keyName,
                       Instant expiresAt) {
        return jdbc.queryForObject("""
                insert into approval_requests (workspace_id, campaign_id, api_key_id, source, key_name, expires_at)
                values (?, ?, ?, ?, ?, ?) returning id
                """, Long.class, workspaceId, campaignId, apiKeyId, source, keyName, Timestamp.from(expiresAt));
    }

    @Override
    public List<ApprovalView> findOpen(Long workspaceId, Instant now) {
        return jdbc.query(OPEN + " order by a.created_at desc limit 200", mapper(now), workspaceId);
    }

    @Override
    public Optional<ApprovalView> findOpenById(Long workspaceId, Long id, Instant now) {
        return jdbc.query(OPEN + " and a.id = ?", mapper(now), workspaceId, id).stream().findFirst();
    }

    @Override
    public long countPending(Long workspaceId, Instant now) {
        Long n = jdbc.queryForObject("""
                select count(*) from approval_requests a
                  join campaigns c on c.id = a.campaign_id and c.status = 'DRAFT'
                 where a.workspace_id = ? and a.discarded_at is null and a.expires_at > ?
                """, Long.class, workspaceId, Timestamp.from(now));
        return n == null ? 0 : n;
    }

    @Override
    public boolean markDiscarded(Long workspaceId, Long id, Instant now) {
        return jdbc.update(
                "update approval_requests set discarded_at = ? where id = ? and workspace_id = ? and discarded_at is null",
                Timestamp.from(now), id, workspaceId) == 1;
    }

    @Override
    public boolean renew(Long workspaceId, Long id, Instant expiresAt) {
        return jdbc.update(
                "update approval_requests set expires_at = ? where id = ? and workspace_id = ? and discarded_at is null",
                Timestamp.from(expiresAt), id, workspaceId) == 1;
    }

    @Override
    public boolean notifyEmailEnabled(Long workspaceId) {
        return jdbc.query("select notify_email from workspace_approval_settings where workspace_id = ?",
                (rs, i) -> rs.getBoolean(1), workspaceId).stream().findFirst().orElse(true);
    }

    @Override
    public void saveNotifyEmail(Long workspaceId, boolean enabled) {
        jdbc.update("""
                insert into workspace_approval_settings (workspace_id, notify_email) values (?, ?)
                on conflict (workspace_id) do update set notify_email = excluded.notify_email, updated_at = now()
                """, workspaceId, enabled);
    }

    @Override
    public List<String> findAdminEmails(Long workspaceId) {
        return jdbc.queryForList("""
                select u.email from users u
                 where u.workspace_id = ? and u.role = 'ADMIN'
                   and not exists (select 1 from deactivated_members d where d.email = u.email)
                 order by u.id
                """, String.class, workspaceId);
    }
}
