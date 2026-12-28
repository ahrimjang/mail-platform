package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.RetentionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * 어댑터: 보존 기간 지난 데이터 정리. 삭제는 작은 묶음 단위다 — 한 문장으로 수백만 행을 지우면
 * 긴 잠금과 WAL 폭증으로 운영 트래픽을 밀어낸다. occurred_at 인덱스(V36)로 오래된 쪽부터 고른다.
 */
@Component
public class JdbcRetentionRepository implements RetentionRepository {

    private final JdbcTemplate jdbc;

    public JdbcRetentionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long countEventsBefore(Instant before) {
        Long n = jdbc.queryForObject("select count(*) from email_events where occurred_at < ?",
                Long.class, Timestamp.from(before));
        return n == null ? 0 : n;
    }

    @Override
    public int deleteEventsBefore(Instant before, int batch) {
        return jdbc.update("""
                delete from email_events
                 where id in (select id from email_events
                               where occurred_at < ?
                               order by occurred_at
                               limit ?)
                """, Timestamp.from(before), batch);
    }

    @Override
    public long countMessagesBefore(Instant before) {
        Long n = jdbc.queryForObject("select count(*) from mail_messages where updated_at < ?",
                Long.class, Timestamp.from(before));
        return n == null ? 0 : n;
    }

    @Override
    public long countApiAuditBefore(Instant before) {
        Long n = jdbc.queryForObject("select count(*) from api_key_audit where created_at < ?",
                Long.class, Timestamp.from(before));
        return n == null ? 0 : n;
    }

    @Override
    public int deleteApiAuditBefore(Instant before, int batch) {
        return jdbc.update("""
                delete from api_key_audit
                 where id in (select id from api_key_audit
                               where created_at < ?
                               order by created_at
                               limit ?)
                """, Timestamp.from(before), batch);
    }
}
