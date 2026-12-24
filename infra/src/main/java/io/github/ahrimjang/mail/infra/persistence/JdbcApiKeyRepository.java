package io.github.ahrimjang.mail.infra.persistence;

import io.github.ahrimjang.mail.core.port.ApiKeyRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 어댑터: API 키와 호출 기록. 키 전체는 어디에도 저장하지 않는다(해시와 앞부분만). */
@Component
public class JdbcApiKeyRepository implements ApiKeyRepository {

    private static final String SELECT = """
            select k.id, k.workspace_id, k.name, k.prefix, k.scopes, k.owner_user_id, u.email as owner_email,
                   k.migrated, k.created_at, k.last_used_at, k.revoked_at
              from api_keys k
              left join users u on u.id = k.owner_user_id
            """;

    private static final RowMapper<ApiKey> MAPPER = (rs, i) -> new ApiKey(
            rs.getLong("id"), rs.getLong("workspace_id"), rs.getString("name"), rs.getString("prefix"),
            rs.getString("scopes"), (Long) rs.getObject("owner_user_id"), rs.getString("owner_email"),
            rs.getBoolean("migrated"), instant(rs.getTimestamp("created_at")),
            instant(rs.getTimestamp("last_used_at")), instant(rs.getTimestamp("revoked_at")));

    private final JdbcTemplate jdbc;

    public JdbcApiKeyRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    @Override
    public Optional<ApiKey> findActiveByHash(String keyHash) {
        return jdbc.query(SELECT + " where k.key_hash = ? and k.revoked_at is null", MAPPER, keyHash)
                .stream().findFirst();
    }

    @Override
    public List<ApiKey> findActiveByWorkspace(Long workspaceId) {
        return jdbc.query(SELECT + " where k.workspace_id = ? and k.revoked_at is null order by k.id", MAPPER, workspaceId);
    }

    @Override
    public long countActive(Long workspaceId) {
        Long n = jdbc.queryForObject(
                "select count(*) from api_keys where workspace_id = ? and revoked_at is null", Long.class, workspaceId);
        return n == null ? 0 : n;
    }

    @Override
    public Long insert(Long workspaceId, String name, String prefix, String keyHash, String scopes, Long ownerUserId) {
        return jdbc.queryForObject("""
                insert into api_keys (workspace_id, name, prefix, key_hash, scopes, owner_user_id)
                values (?, ?, ?, ?, ?, ?) returning id
                """, Long.class, workspaceId, name, prefix, keyHash, scopes, ownerUserId);
    }

    @Override
    public boolean revoke(Long workspaceId, Long keyId, Instant now) {
        return jdbc.update(
                "update api_keys set revoked_at = ? where id = ? and workspace_id = ? and revoked_at is null",
                Timestamp.from(now), keyId, workspaceId) == 1;
    }

    @Override
    public int revokeAll(Long workspaceId, Instant now) {
        return jdbc.update("update api_keys set revoked_at = ? where workspace_id = ? and revoked_at is null",
                Timestamp.from(now), workspaceId);
    }

    @Override
    public void touchLastUsed(Long keyId, Instant now) {
        jdbc.update("""
                update api_keys set last_used_at = ?
                 where id = ? and (last_used_at is null or last_used_at < ?)
                """, Timestamp.from(now), keyId, Timestamp.from(now.minusSeconds(60)));
    }

    @Override
    public void audit(Long keyId, Long workspaceId, String action, String argsDigest, String outcome, Long campaignId) {
        jdbc.update("""
                insert into api_key_audit (api_key_id, workspace_id, action, args_digest, outcome, campaign_id)
                values (?, ?, ?, ?, ?, ?)
                """, keyId, workspaceId, action, argsDigest, outcome, campaignId);
    }
}
