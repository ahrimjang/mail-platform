package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.ToolUsageRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

/** 어댑터: 도구 사용 횟수 — 날짜별 한 행을 upsert 로 올린다. */
@Component
public class JdbcToolUsageRepository implements ToolUsageRepository {

    private final JdbcTemplate jdbc;

    public JdbcToolUsageRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void increment(String tool, LocalDate day) {
        jdbc.update("insert into tool_usage_daily (tool, day, uses) values (?, ?, 1) "
                + "on conflict (tool, day) do update set uses = tool_usage_daily.uses + 1", tool, Date.valueOf(day));
    }

    @Override
    public List<Row> findSince(LocalDate since) {
        return jdbc.query("select tool, day, uses from tool_usage_daily where day >= ? order by day desc, tool",
                (rs, i) -> new Row(rs.getString("tool"), rs.getDate("day").toLocalDate(), rs.getLong("uses")),
                Date.valueOf(since));
    }
}
