package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.PlatformAlertRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 어댑터: PK 충돌 무시 INSERT 한 문장 — 영향 행 수 1 이 claim 승리. */
@Component
public class JdbcPlatformAlertRepository implements PlatformAlertRepository {

    private final JdbcTemplate jdbc;

    public JdbcPlatformAlertRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean claim(String alertKey) {
        return jdbc.update(
                "insert into platform_alerts (alert_key) values (?) on conflict (alert_key) do nothing",
                alertKey) == 1;
    }
}
