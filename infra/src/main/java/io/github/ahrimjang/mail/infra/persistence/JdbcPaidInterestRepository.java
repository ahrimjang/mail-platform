package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.PaidInterestRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/** 어댑터: 유료 요금제 알림 신청 — 중복은 유니크 충돌 무시(ON CONFLICT DO NOTHING)로 한 건만 남긴다. */
@Component
public class JdbcPaidInterestRepository implements PaidInterestRepository {

    private final JdbcTemplate jdbc;

    public JdbcPaidInterestRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean add(Entry e) {
        return jdbc.update(
                "insert into paid_plan_interest (email, plan, expected_monthly_sends, workspace_id, source, ref) "
                        + "values (?, ?, ?, ?, ?, ?) on conflict (email) do nothing",
                e.email(), e.plan(), e.expectedMonthlySends(), e.workspaceId(), e.source(), e.ref()) == 1;
    }

    @Override
    public long count() {
        Long n = jdbc.queryForObject("select count(*) from paid_plan_interest", Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public List<Entry> findRecent(int limit) {
        return jdbc.query(
                "select email, plan, expected_monthly_sends, workspace_id, source, ref, created_at "
                        + "from paid_plan_interest order by created_at desc, id desc limit ?",
                (rs, i) -> new Entry(rs.getString("email"), rs.getString("plan"),
                        (Integer) rs.getObject("expected_monthly_sends"),
                        rs.getObject("workspace_id") == null ? null : rs.getLong("workspace_id"),
                        rs.getString("source"), rs.getString("ref"),
                        rs.getTimestamp("created_at").toInstant()),
                limit);
    }
}
