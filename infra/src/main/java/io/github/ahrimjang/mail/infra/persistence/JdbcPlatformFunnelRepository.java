package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.common.OpsFunnelView;
import io.github.ahrimjang.mail.core.port.PlatformFunnelRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 어댑터: 가입→결제 퍼널. 집계 테이블 없이 원본 테이블을 직접 센다 — 운영자가 주 1회쯤 보는
 * 화면이라 그때 한 번 세는 비용이 테이블을 따로 유지하는 비용보다 싸다.
 * 워크스페이스마다 "지금까지 이 단계에 도달했는가"를 EXISTS·집계로 판정한 뒤 가입 주로 묶는다.
 */
@Component
public class JdbcPlatformFunnelRepository implements PlatformFunnelRepository {

    /** 워크스페이스 한 줄에 단계 도달 여부를 붙인 뒤 그룹으로 센다. {@code %s} = 주 컬럼, 조건, 그룹. */
    private static final String FUNNEL = """
            select %s as week_start,
                   count(*) as signups,
                   count(*) filter (where exists (
                       select 1 from users u where u.workspace_id = w.id and u.email_verified_at is not null)) as verified,
                   count(*) filter (where exists (
                       select 1 from contacts c where c.workspace_id = w.id)) as with_contact,
                   count(*) filter (where s.sent >= 1) as first_send,
                   count(*) filter (where s.sent >= ?) as graduated,
                   count(*) filter (where w.billing_key is not null) as card_registered,
                   count(*) filter (where exists (
                       select 1 from payments p where p.workspace_id = w.id and p.status = 'APPROVED')) as paid,
                   count(*) filter (where exists (
                       select 1 from api_keys k where k.workspace_id = w.id and k.migrated = false)) as api_key_issued,
                   count(*) filter (where exists (
                       select 1 from api_key_audit a where a.workspace_id = w.id and a.action = 'subscribe'
                          and a.outcome <> 'REJECTED')) as subscribe_api_used,
                   count(*) filter (where exists (
                       select 1 from paid_plan_interest pi where pi.workspace_id = w.id)) as paid_interest
              from workspaces w
              left join lateral (
                       select count(*) as sent
                         from mail_messages m
                         join campaigns c on c.id = m.campaign_id
                        where c.workspace_id = w.id and m.status = 'SENT') s on true
            %s
            """;

    private static final RowMapper<OpsFunnelView.Week> MAPPER = (rs, i) -> new OpsFunnelView.Week(
            rs.getString("week_start"),
            rs.getLong("signups"), rs.getLong("verified"), rs.getLong("with_contact"),
            rs.getLong("first_send"), rs.getLong("graduated"),
            rs.getLong("card_registered"), rs.getLong("paid"),
            rs.getLong("api_key_issued"), rs.getLong("subscribe_api_used"), rs.getLong("paid_interest"));

    private final JdbcTemplate jdbc;

    public JdbcPlatformFunnelRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<OpsFunnelView.Week> weeklyCohorts(Instant since, ZoneId zone, int warmupThreshold) {
        // date_trunc('week') 는 월요일 시작 — 운영자의 현지 시간대로 주를 자른다
        String week = "to_char(date_trunc('week', w.created_at at time zone ?), 'YYYY-MM-DD')";
        String sql = FUNNEL.formatted(week, "where w.created_at >= ? group by 1 order by 1 desc");
        return jdbc.query(sql, MAPPER, zone.getId(), warmupThreshold, Timestamp.from(since));
    }

    @Override
    public OpsFunnelView.Week total(int warmupThreshold) {
        String sql = FUNNEL.formatted("null::text", "");
        return jdbc.queryForObject(sql, MAPPER, warmupThreshold);
    }

    @Override
    public List<OpsFunnelView.Week> byRef(int warmupThreshold) {
        String sql = FUNNEL.formatted("r.ref",
                "left join workspace_signup_refs r on r.workspace_id = w.id group by 1 order by 2 desc, 1");
        return jdbc.query(sql, MAPPER, warmupThreshold);
    }

    @Override
    public List<OpsFunnelView.Week> byPurpose(int warmupThreshold) {
        String sql = FUNNEL.formatted("pr.purpose",
                "left join workspace_profiles pr on pr.workspace_id = w.id group by 1 order by 2 desc, 1");
        return jdbc.query(sql, MAPPER, warmupThreshold);
    }

    @Override
    public Map<String, Long> workspacesByPlan() {
        return counts("select plan, count(*) as n from workspaces group by plan");
    }

    @Override
    public Map<String, Long> billedWorkspacesByPlan() {
        return counts("""
                select w.plan, count(*) as n
                  from workspaces w
                  join workspace_subscriptions s on s.workspace_id = w.id
                 group by w.plan
                """);
    }

    private Map<String, Long> counts(String sql) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            result.put(rs.getString("plan"), rs.getLong("n"));
        });
        return result;
    }
}
