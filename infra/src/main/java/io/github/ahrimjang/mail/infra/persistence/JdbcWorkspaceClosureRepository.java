package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.WorkspaceClosureRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 어댑터: 워크스페이스 탈퇴 신청 — 워크스페이스당 한 행, 신청·취소는 조건부 한 문장(claim). */
@Component
public class JdbcWorkspaceClosureRepository implements WorkspaceClosureRepository {

    private static final RowMapper<Closure> MAPPER = (rs, i) -> new Closure(
            rs.getLong("workspace_id"), rs.getString("requested_by"),
            rs.getTimestamp("requested_at").toInstant(), rs.getTimestamp("purge_after").toInstant(),
            rs.getTimestamp("purged_at") == null ? null : rs.getTimestamp("purged_at").toInstant());

    private final JdbcTemplate jdbc;

    public JdbcWorkspaceClosureRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Closure> find(Long workspaceId) {
        return jdbc.query("select * from workspace_closures where workspace_id = ?", MAPPER, workspaceId)
                .stream().findFirst();
    }

    @Override
    public boolean request(Long workspaceId, String requestedBy, Instant now, Instant purgeAfter) {
        return jdbc.update("""
                insert into workspace_closures (workspace_id, requested_by, requested_at, purge_after)
                values (?, ?, ?, ?)
                on conflict (workspace_id) do nothing
                """, workspaceId, requestedBy, Timestamp.from(now), Timestamp.from(purgeAfter)) == 1;
    }

    @Override
    public boolean cancelIfWithinGrace(Long workspaceId, Instant now) {
        return jdbc.update("""
                delete from workspace_closures
                 where workspace_id = ? and purged_at is null and purge_after > ?
                """, workspaceId, Timestamp.from(now)) == 1;
    }

    @Override
    public List<Closure> findDue(Instant now, int limit) {
        return jdbc.query("""
                select * from workspace_closures
                 where purged_at is null and purge_after <= ?
                 order by purge_after
                 limit ?
                """, MAPPER, Timestamp.from(now), limit);
    }

    @Override
    public Footprint footprint(Long workspaceId) {
        return jdbc.queryForObject("""
                select w.name, w.plan,
                       (select count(*) from users u where u.workspace_id = w.id) as users,
                       (select count(*) from contacts c where c.workspace_id = w.id) as contacts,
                       (select count(*) from campaigns c where c.workspace_id = w.id) as campaigns,
                       (select count(*) from mail_messages m join campaigns c on c.id = m.campaign_id
                         where c.workspace_id = w.id) as messages,
                       (select count(*) from payments p where p.workspace_id = w.id) as payments,
                       exists (select 1 from workspace_subscriptions s where s.workspace_id = w.id) as subscribed
                  from workspaces w where w.id = ?
                """, (rs, i) -> new Footprint(rs.getString("name"), rs.getString("plan"), rs.getLong("users"),
                        rs.getLong("contacts"), rs.getLong("campaigns"), rs.getLong("messages"),
                        rs.getLong("payments"), rs.getBoolean("subscribed")), workspaceId);
    }
}
