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
    public long countActiveCampaigns(Long workspaceId) {
        Long n = jdbc.queryForObject("""
                select count(*) from campaigns
                 where workspace_id = ?
                   and (status in ('EXPANDING', 'SENDING') or (status = 'QUEUED' and enqueued_at is not null))
                """, Long.class, workspaceId);
        return n == null ? 0 : n;
    }

    @Override
    public List<Long> findScheduledCampaignIds(Long workspaceId) {
        return jdbc.queryForList("""
                select id from campaigns
                 where workspace_id = ? and status = 'QUEUED' and enqueued_at is null and scheduled_at is not null
                 order by id
                """, Long.class, workspaceId);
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

    @Override
    public List<Closure> findDue(Instant now, int limit) {
        return jdbc.query("""
                select * from workspace_closures
                 where purged_at is null and purge_after <= ?
                 order by purge_after
                 limit ?
                """, MAPPER, Timestamp.from(now), limit);
    }

    private static final int MESSAGE_BATCH = 5_000;

    @Override
    public PurgeResult purge(Long workspaceId, Instant now) {
        // 유예가 끝났고 아직 파기되지 않은 신청만 — 조건이 안 맞으면 한 행도 건드리지 않는다
        Integer due = jdbc.queryForObject("""
                select count(*) from workspace_closures
                 where workspace_id = ? and purged_at is null and purge_after <= ?
                """, Integer.class, workspaceId, Timestamp.from(now));
        if (due == null || due == 0) {
            return PurgeResult.SKIPPED;
        }
        List<String> uploadFiles = jdbc.queryForList(
                "select stored_name from workspace_uploads where workspace_id = ?", String.class, workspaceId);
        String campaignsOf = "(select id from campaigns where workspace_id = ?)";
        String listsOf = "(select id from contact_lists where workspace_id = ?)";
        String usersOf = "(select id from users where workspace_id = ?)";
        long rows = 0;
        // 발송 기록은 양이 많을 수 있어 나눠 지운다
        int deleted;
        do {
            deleted = jdbc.update("delete from mail_messages where id in (select m.id from mail_messages m "
                    + "join campaigns c on c.id = m.campaign_id where c.workspace_id = ? limit " + MESSAGE_BATCH + ")", workspaceId);
            rows += deleted;
        } while (deleted == MESSAGE_BATCH);
        for (String sql : List.of(
                "delete from email_events where campaign_id in " + campaignsOf,
                "delete from message_engagements where campaign_id in " + campaignsOf,
                "delete from campaign_delivery_snapshots where campaign_id in " + campaignsOf,
                "delete from campaign_engagement_counts where campaign_id in " + campaignsOf,
                "delete from notifications where workspace_id = ?",
                "delete from campaigns where workspace_id = ?",
                "delete from list_memberships where list_id in " + listsOf,
                "delete from list_unsubscribes where list_id in " + listsOf,
                "delete from subscription_consents where workspace_id = ?",
                "delete from contact_lists where workspace_id = ?",
                "delete from contacts where workspace_id = ?",
                "delete from suppressions where workspace_id = ?",
                "delete from emails where workspace_id = ?",
                "delete from hidden_builtin_templates where workspace_id = ?",
                "delete from templates where workspace_id = ?",
                "delete from workspace_uploads where workspace_id = ?",
                "delete from workspace_ad_settings where workspace_id = ?",
                "delete from workspace_subscription_settings where workspace_id = ?",
                "delete from workspace_send_buckets where workspace_id = ?",
                "delete from workspace_signup_refs where workspace_id = ?",
                "delete from workspace_invites where workspace_id = ?",
                "delete from api_key_audit where workspace_id = ?",
                "delete from api_keys where workspace_id = ?",
                // 자동 결제 대상에서 뺀다 — 파기된 워크스페이스에 청구가 가지 않게
                "delete from workspace_subscriptions where workspace_id = ?",
                "delete from password_reset_tokens where user_id in " + usersOf,
                "delete from email_verification_tokens where user_id in " + usersOf,
                "delete from deactivated_members where workspace_id = ?",
                "delete from users where workspace_id = ?",
                "update workspaces set api_key = null, billing_key = null where id = ?")) {
            rows += jdbc.update(sql, workspaceId);
        }
        jdbc.update("update workspace_closures set purged_at = ? where workspace_id = ?", Timestamp.from(now), workspaceId);
        return new PurgeResult(true, rows, uploadFiles);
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
