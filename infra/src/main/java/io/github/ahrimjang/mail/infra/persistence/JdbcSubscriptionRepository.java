package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.domain.Subscription;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 어댑터: 구독 청구 주기. 모든 전이가 "내가 본 상태 그대로일 때만" 적용되는 조건부
 * UPDATE 한 문장이다 — 영향 행 수 1 이 곧 claim 승리. JPA 엔티티를 두지 않는 이유도
 * 같다(엔티티 저장은 행 전체를 덮어써 조건을 걸 수 없다).
 */
@Component
public class JdbcSubscriptionRepository implements SubscriptionRepository {

    private static final RowMapper<Subscription> MAPPER = (rs, i) -> new Subscription(
            rs.getLong("workspace_id"),
            rs.getDate("period_due").toLocalDate(),
            rs.getDate("next_attempt_at") == null ? null : rs.getDate("next_attempt_at").toLocalDate(),
            rs.getInt("failed_attempts"),
            rs.getDate("grace_until") == null ? null : rs.getDate("grace_until").toLocalDate(),
            rs.getString("pending_plan") == null ? null
                    : io.github.ahrimjang.mail.core.domain.Plan.valueOf(rs.getString("pending_plan")));

    private final JdbcTemplate jdbc;

    public JdbcSubscriptionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Subscription> find(Long workspaceId) {
        return jdbc.query("""
                select workspace_id, period_due, next_attempt_at, failed_attempts, grace_until, pending_plan
                  from workspace_subscriptions where workspace_id = ?
                """, MAPPER, workspaceId).stream().findFirst();
    }

    @Override
    public void start(Long workspaceId, LocalDate periodDue) {
        jdbc.update("""
                insert into workspace_subscriptions (workspace_id, period_due, next_attempt_at)
                values (?, ?, ?)
                on conflict (workspace_id) do update
                   set period_due = excluded.period_due,
                       next_attempt_at = excluded.next_attempt_at,
                       failed_attempts = 0,
                       grace_until = null,
                       pending_plan = null,
                       claimed_at = null,
                       updated_at = now()
                """, workspaceId, Date.valueOf(periodDue), Date.valueOf(periodDue));
    }

    @Override
    public void delete(Long workspaceId) {
        jdbc.update("delete from workspace_subscriptions where workspace_id = ?", workspaceId);
    }

    @Override
    public int deleteForFreePlans() {
        return jdbc.update("""
                delete from workspace_subscriptions s
                 using workspaces w
                 where w.id = s.workspace_id and w.plan = 'STARTER'
                """);
    }

    @Override
    public List<Subscription> findDue(LocalDate today, Instant staleBefore, int limit) {
        return jdbc.query("""
                select workspace_id, period_due, next_attempt_at, failed_attempts, grace_until, pending_plan
                  from workspace_subscriptions
                 where next_attempt_at <= ?
                   and (claimed_at is null or claimed_at < ?)
                 order by next_attempt_at, workspace_id
                 limit ?
                """, MAPPER, Date.valueOf(today), Timestamp.from(staleBefore), limit);
    }

    @Override
    public boolean claim(Subscription seen, LocalDate today, Instant now, Instant staleBefore) {
        return jdbc.update("""
                update workspace_subscriptions
                   set claimed_at = ?, updated_at = now()
                 where workspace_id = ? and period_due = ? and failed_attempts = ?
                   and next_attempt_at <= ?
                   and (claimed_at is null or claimed_at < ?)
                """, Timestamp.from(now), seen.workspaceId(), Date.valueOf(seen.periodDue()),
                seen.failedAttempts(), Date.valueOf(today), Timestamp.from(staleBefore)) == 1;
    }

    @Override
    public boolean advance(Subscription seen, LocalDate nextDue) {
        return jdbc.update("""
                update workspace_subscriptions
                   set period_due = ?, next_attempt_at = ?, failed_attempts = 0,
                       grace_until = null, claimed_at = null, updated_at = now()
                 where workspace_id = ? and period_due = ?
                """, Date.valueOf(nextDue), Date.valueOf(nextDue),
                seen.workspaceId(), Date.valueOf(seen.periodDue())) == 1;
    }

    @Override
    public boolean recordFailure(Subscription seen, LocalDate nextAttemptAt, LocalDate graceUntil) {
        return jdbc.update("""
                update workspace_subscriptions
                   set failed_attempts = failed_attempts + 1, next_attempt_at = ?,
                       grace_until = coalesce(grace_until, ?),
                       claimed_at = null, updated_at = now()
                 where workspace_id = ? and period_due = ? and failed_attempts = ?
                """, nextAttemptAt == null ? null : Date.valueOf(nextAttemptAt),
                graceUntil == null ? null : Date.valueOf(graceUntil),
                seen.workspaceId(), Date.valueOf(seen.periodDue()), seen.failedAttempts()) == 1;
    }

    @Override
    public boolean makeDueNow(Subscription seen, LocalDate today) {
        return jdbc.update("""
                update workspace_subscriptions
                   set next_attempt_at = ?, updated_at = now()
                 where workspace_id = ? and period_due = ? and failed_attempts = ?
                   and failed_attempts > 0
                """, Date.valueOf(today), seen.workspaceId(), Date.valueOf(seen.periodDue()),
                seen.failedAttempts()) == 1;
    }

    @Override
    public List<Subscription> findGraceExpired(LocalDate today, int limit) {
        return jdbc.query("""
                select workspace_id, period_due, next_attempt_at, failed_attempts, grace_until, pending_plan
                  from workspace_subscriptions
                 where next_attempt_at is null and grace_until < ?
                 order by grace_until, workspace_id
                 limit ?
                """, MAPPER, Date.valueOf(today), limit);
    }

    @Override
    public boolean deleteIfGraceExpired(Subscription seen, LocalDate today) {
        return jdbc.update("""
                delete from workspace_subscriptions
                 where workspace_id = ? and period_due = ?
                   and next_attempt_at is null and grace_until < ?
                """, seen.workspaceId(), Date.valueOf(seen.periodDue()), Date.valueOf(today)) == 1;
    }

    @Override
    public boolean setPendingPlan(Long workspaceId, io.github.ahrimjang.mail.core.domain.Plan pendingPlan) {
        return jdbc.update("""
                update workspace_subscriptions
                   set pending_plan = ?, updated_at = now()
                 where workspace_id = ?
                """, pendingPlan == null ? null : pendingPlan.name(), workspaceId) == 1;
    }

    @Override
    public List<Subscription> findPendingDue(LocalDate today, int limit) {
        return jdbc.query("""
                select workspace_id, period_due, next_attempt_at, failed_attempts, grace_until, pending_plan
                  from workspace_subscriptions
                 where pending_plan is not null and period_due <= ?
                 order by period_due, workspace_id
                 limit ?
                """, MAPPER, Date.valueOf(today), limit);
    }

    @Override
    public boolean clearPendingPlan(Subscription seen) {
        return jdbc.update("""
                update workspace_subscriptions
                   set pending_plan = null, updated_at = now()
                 where workspace_id = ? and period_due = ? and pending_plan = ?
                """, seen.workspaceId(), Date.valueOf(seen.periodDue()), seen.pendingPlan().name()) == 1;
    }

    @Override
    public boolean deleteIfCancelDue(Subscription seen, LocalDate today) {
        return jdbc.update("""
                delete from workspace_subscriptions
                 where workspace_id = ? and pending_plan = 'STARTER' and period_due <= ?
                """, seen.workspaceId(), Date.valueOf(today)) == 1;
    }

    @Override
    public List<Subscription> findPastDue() {
        return jdbc.query("""
                select workspace_id, period_due, next_attempt_at, failed_attempts, grace_until, pending_plan
                  from workspace_subscriptions
                 where failed_attempts > 0
                """, MAPPER);
    }

    @Override
    public void release(Subscription seen) {
        jdbc.update("""
                update workspace_subscriptions
                   set claimed_at = null, updated_at = now()
                 where workspace_id = ? and period_due = ? and failed_attempts = ?
                """, seen.workspaceId(), Date.valueOf(seen.periodDue()), seen.failedAttempts());
    }
}
