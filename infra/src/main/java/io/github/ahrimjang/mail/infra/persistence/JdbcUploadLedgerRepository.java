package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.UploadLedgerRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 어댑터: 업로드 장부. */
@Component
public class JdbcUploadLedgerRepository implements UploadLedgerRepository {

    private final JdbcTemplate jdbc;

    public JdbcUploadLedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long totalBytes(Long workspaceId) {
        Long n = jdbc.queryForObject(
                "select coalesce(sum(bytes), 0) from workspace_uploads where workspace_id = ?", Long.class, workspaceId);
        return n == null ? 0 : n;
    }

    @Override
    public void record(Long workspaceId, String storedName, long bytes) {
        jdbc.update("insert into workspace_uploads (workspace_id, stored_name, bytes) values (?, ?, ?)",
                workspaceId, storedName, bytes);
    }
}
