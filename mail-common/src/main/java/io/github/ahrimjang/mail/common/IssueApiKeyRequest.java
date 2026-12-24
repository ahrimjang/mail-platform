package io.github.ahrimjang.mail.common;

import java.util.List;

/** 새 API 키 발급 요청 — scopes 가 비면 "구독" 하나만 준다. */
public record IssueApiKeyRequest(String name, List<String> scopes) {
}
