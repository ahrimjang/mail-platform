package io.github.ahrimjang.mail.common;

/** 발급 직후 응답 — 키 전체(key)는 이 응답에서만 볼 수 있다. */
public record IssuedApiKeyView(String key, ApiKeyView info) {
}
