package io.github.ahrimjang.mail.common;

import java.time.Instant;
import java.util.List;

/**
 * API 키 한 줄 — 키 전체는 담지 않는다(발급 때 한 번만 보인다).
 *
 * @param prefix     키의 앞부분(화면에서 구분용)
 * @param scopes     권한 범위: subscribe · read · draft · send
 * @param ownerEmail 발급한 사람(예전 구독 키에서 옮겨 온 키는 null)
 * @param migrated   예전 구독 API 키에서 옮겨 온 키인가
 */
public record ApiKeyView(Long id, String name, String prefix, List<String> scopes, String ownerEmail,
                         boolean migrated, Instant createdAt, Instant lastUsedAt) {
}
