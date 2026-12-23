package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.SignupRefRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 어댑터: 가입 유입 경로 — 워크스페이스당 한 행, 만든 직후에만 들어간다. */
@Component
public class JdbcSignupRefRepository implements SignupRefRepository {

    private final JdbcTemplate jdbc;

    public JdbcSignupRefRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void recordForNewWorkspace(String email, String ref) {
        jdbc.update("""
                insert into workspace_signup_refs (workspace_id, ref)
                select w.id, ?
                  from users u
                  join workspaces w on w.id = u.workspace_id
                 where u.email = ?
                   and w.created_at > now() - interval '5 minutes'
                on conflict (workspace_id) do nothing
                """, ref, email);
    }
}
