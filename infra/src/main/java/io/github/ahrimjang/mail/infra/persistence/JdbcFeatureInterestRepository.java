package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.FeatureInterestRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/** 어댑터: 기능 알림 신청 — 중복은 유니크 충돌 무시(ON CONFLICT DO NOTHING)로 한 건만 남긴다. */
@Component
public class JdbcFeatureInterestRepository implements FeatureInterestRepository {

    private final JdbcTemplate jdbc;

    public JdbcFeatureInterestRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean add(Entry e) {
        return jdbc.update("insert into feature_interest (feature, email, note, ref) values (?, ?, ?, ?) "
                + "on conflict (feature, email) do nothing", e.feature(), e.email(), e.note(), e.ref()) == 1;
    }

    @Override
    public long count() {
        Long n = jdbc.queryForObject("select count(*) from feature_interest", Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public List<Entry> findRecent(int limit) {
        return jdbc.query("select feature, email, note, ref, created_at from feature_interest "
                        + "order by created_at desc, id desc limit ?",
                (rs, i) -> new Entry(rs.getString("feature"), rs.getString("email"), rs.getString("note"),
                        rs.getString("ref"), rs.getTimestamp("created_at").toInstant()),
                limit);
    }
}
