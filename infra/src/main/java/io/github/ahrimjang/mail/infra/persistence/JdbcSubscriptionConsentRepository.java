package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.SubscriptionConsentRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 어댑터: 구독 동의 증빙·확인 대기열. 발송권은 조건부 UPDATE 한 문장으로 잡는다. */
@Component
public class JdbcSubscriptionConsentRepository implements SubscriptionConsentRepository {

    private final JdbcTemplate jdbc;

    public JdbcSubscriptionConsentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean doubleOptInEnabled(Long workspaceId) {
        return jdbc.query("select double_opt_in from workspace_subscription_settings where workspace_id = ?",
                (rs, i) -> rs.getBoolean(1), workspaceId).stream().findFirst().orElse(false);
    }

    @Override
    public void setDoubleOptIn(Long workspaceId, boolean enabled) {
        jdbc.update("""
                insert into workspace_subscription_settings (workspace_id, double_opt_in) values (?, ?)
                on conflict (workspace_id) do update set double_opt_in = excluded.double_opt_in, updated_at = now()
                """, workspaceId, enabled);
    }

    @Override
    public String savePending(Long workspaceId, String email, String firstName, String lastName, Long listId,
                              String token, String requestedIp, Instant now) {
        return jdbc.queryForObject("""
                insert into subscription_consents
                       (workspace_id, email, first_name, last_name, list_id, token, requested_at, requested_ip)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (workspace_id, email) do update
                   set first_name = excluded.first_name, last_name = excluded.last_name,
                       list_id = excluded.list_id,
                       token = case when subscription_consents.confirmed_at is null
                                    then subscription_consents.token else excluded.token end,
                       requested_at = excluded.requested_at, requested_ip = excluded.requested_ip,
                       confirmed_at = null, confirmed_ip = null
                returning token
                """, String.class,
                workspaceId, email, firstName, lastName, listId, token, Timestamp.from(now), requestedIp);
    }

    @Override
    public void saveConfirmed(Long workspaceId, String email, Long listId, String token, String ip, Instant now) {
        jdbc.update("""
                insert into subscription_consents
                       (workspace_id, email, list_id, token, requested_at, requested_ip, confirmed_at, confirmed_ip)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (workspace_id, email) do nothing
                """, workspaceId, email, listId, token, Timestamp.from(now), ip, Timestamp.from(now), ip);
    }

    @Override
    public boolean claimMailSend(Long workspaceId, String email, Instant now, Instant notSince) {
        return jdbc.update("""
                update subscription_consents
                   set mail_sent_at = ?
                 where workspace_id = ? and email = ? and confirmed_at is null
                   and (mail_sent_at is null or mail_sent_at < ?)
                """, Timestamp.from(now), workspaceId, email, Timestamp.from(notSince)) == 1;
    }

    @Override
    public long countMailsSince(Long workspaceId, Instant since) {
        Long n = jdbc.queryForObject(
                "select count(*) from subscription_consents where workspace_id = ? and mail_sent_at >= ?",
                Long.class, workspaceId, Timestamp.from(since));
        return n == null ? 0 : n;
    }

    @Override
    public Optional<Consent> findByToken(String token) {
        return jdbc.query("""
                select workspace_id, email, first_name, last_name, list_id, requested_at, confirmed_at
                  from subscription_consents where token = ?
                """,
                (rs, i) -> new Consent(rs.getLong("workspace_id"), rs.getString("email"),
                        rs.getString("first_name"), rs.getString("last_name"),
                        (Long) rs.getObject("list_id"),
                        rs.getTimestamp("requested_at").toInstant(),
                        rs.getTimestamp("confirmed_at") == null ? null : rs.getTimestamp("confirmed_at").toInstant()),
                token).stream().findFirst();
    }

    @Override
    public void markConfirmed(String token, String ip, Instant now) {
        jdbc.update("""
                update subscription_consents set confirmed_at = ?, confirmed_ip = ?
                 where token = ? and confirmed_at is null
                """, Timestamp.from(now), ip, token);
    }

    @Override
    public List<ExportRow> export(Long workspaceId) {
        return jdbc.query("""
                select c.email, c.consent_source, c.consented_at,
                       s.requested_at, s.requested_ip, s.confirmed_at, s.confirmed_ip
                  from contacts c
                  left join subscription_consents s
                         on s.workspace_id = c.workspace_id and s.email = lower(c.email)
                 where c.workspace_id = ?
                 order by c.id
                """,
                (rs, i) -> new ExportRow(rs.getString("email"), rs.getString("consent_source"),
                        instant(rs.getTimestamp("consented_at")), instant(rs.getTimestamp("requested_at")),
                        rs.getString("requested_ip"), instant(rs.getTimestamp("confirmed_at")),
                        rs.getString("confirmed_ip")),
                workspaceId);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
