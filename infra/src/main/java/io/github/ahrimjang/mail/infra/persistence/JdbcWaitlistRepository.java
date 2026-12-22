package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.WaitlistRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/** 어댑터: 가입 대기 신청 — 중복은 유니크 충돌 무시(ON CONFLICT DO NOTHING)로 한 건만 남긴다. */
@Component
public class JdbcWaitlistRepository implements WaitlistRepository {

    private final JdbcTemplate jdbc;

    public JdbcWaitlistRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean add(String email) {
        return jdbc.update(
                "insert into signup_waitlist (email) values (?) on conflict (email) do nothing", email) == 1;
    }

    @Override
    public long count() {
        Long n = jdbc.queryForObject("select count(*) from signup_waitlist", Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public List<Entry> findAll(int limit) {
        return jdbc.query(
                "select email, created_at from signup_waitlist order by created_at, id limit ?",
                (rs, i) -> new Entry(rs.getString("email"), rs.getTimestamp("created_at").toInstant()),
                limit);
    }
}
