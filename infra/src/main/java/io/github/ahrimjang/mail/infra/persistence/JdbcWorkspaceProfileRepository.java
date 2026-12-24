package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.common.WorkspaceProfileView;
import io.github.ahrimjang.mail.core.port.WorkspaceProfileRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 어댑터: 워크스페이스 주 용도 — 워크스페이스당 한 행, 저장은 upsert. */
@Component
public class JdbcWorkspaceProfileRepository implements WorkspaceProfileRepository {

    private final JdbcTemplate jdbc;

    public JdbcWorkspaceProfileRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public WorkspaceProfileView find(Long workspaceId) {
        return jdbc.queryForObject("""
                select p.workspace_id is not null as asked, p.purpose,
                       exists (select 1 from api_keys k where k.workspace_id = w.id and k.revoked_at is null) as api_key_issued,
                       (select count(*) from contact_lists l where l.workspace_id = w.id) as list_count,
                       coalesce((select s.double_opt_in from workspace_subscription_settings s
                                  where s.workspace_id = w.id), false) as double_opt_in
                  from workspaces w
                  left join workspace_profiles p on p.workspace_id = w.id
                 where w.id = ?
                """, (rs, i) -> new WorkspaceProfileView(rs.getBoolean("asked"), rs.getString("purpose"),
                        rs.getBoolean("api_key_issued"), rs.getLong("list_count"), rs.getBoolean("double_opt_in")),
                workspaceId);
    }

    @Override
    public void save(Long workspaceId, String purpose) {
        jdbc.update("""
                insert into workspace_profiles (workspace_id, purpose) values (?, ?)
                on conflict (workspace_id) do update set purpose = excluded.purpose, updated_at = now()
                """, workspaceId, purpose);
    }
}
