package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.AdSettingsRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** 어댑터: 광고성 정보 표기 설정 — 워크스페이스당 한 행, 저장은 upsert. */
@Component
public class JdbcAdSettingsRepository implements AdSettingsRepository {

    private final JdbcTemplate jdbc;

    public JdbcAdSettingsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Settings> find(Long workspaceId) {
        return jdbc.query("""
                select ad_default, sender_name, sender_email, sender_phone, sender_address
                  from workspace_ad_settings where workspace_id = ?
                """,
                (rs, i) -> new Settings(rs.getBoolean("ad_default"), rs.getString("sender_name"),
                        rs.getString("sender_email"), rs.getString("sender_phone"),
                        rs.getString("sender_address")),
                workspaceId).stream().findFirst();
    }

    @Override
    public void save(Long workspaceId, Settings settings) {
        jdbc.update("""
                insert into workspace_ad_settings
                       (workspace_id, ad_default, sender_name, sender_email, sender_phone, sender_address)
                values (?, ?, ?, ?, ?, ?)
                on conflict (workspace_id) do update
                   set ad_default = excluded.ad_default,
                       sender_name = excluded.sender_name,
                       sender_email = excluded.sender_email,
                       sender_phone = excluded.sender_phone,
                       sender_address = excluded.sender_address,
                       updated_at = now()
                """, workspaceId, settings.adDefault(), settings.senderName(), settings.senderEmail(),
                settings.senderPhone(), settings.senderAddress());
    }
}
