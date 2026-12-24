package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** API 키와 키 호출 기록 저장소 포트. */
public interface ApiKeyRepository {

    record ApiKey(Long id, Long workspaceId, String name, String prefix, String scopes, Long ownerUserId,
                  String ownerEmail, boolean migrated, Instant createdAt, Instant lastUsedAt, Instant revokedAt) {

        public List<String> scopeList() {
            return scopes == null || scopes.isBlank() ? List.of() : List.of(scopes.split(","));
        }

        public boolean has(String scope) {
            return scopeList().contains(scope);
        }
    }

    /** 폐기되지 않은 키를 해시로 찾는다. */
    Optional<ApiKey> findActiveByHash(String keyHash);

    /** 폐기되지 않은 키 목록 — 만든 순. */
    List<ApiKey> findActiveByWorkspace(Long workspaceId);

    long countActive(Long workspaceId);

    Long insert(Long workspaceId, String name, String prefix, String keyHash, String scopes, Long ownerUserId);

    /** 폐기 claim — 이 워크스페이스의 살아 있는 키일 때만. */
    boolean revoke(Long workspaceId, Long keyId, Instant now);

    /** 워크스페이스의 살아 있는 키를 전부 폐기하고 그 수를 돌려준다. */
    int revokeAll(Long workspaceId, Instant now);

    /** 마지막 사용 시각 — 호출마다 쓰지 않도록 1분에 한 번만 갱신한다. */
    void touchLastUsed(Long keyId, Instant now);

    /** 호출 기록 한 줄. argsDigest 는 인자의 해시(원문 아님). */
    void audit(Long keyId, Long workspaceId, String action, String argsDigest, String outcome, Long campaignId);
}
