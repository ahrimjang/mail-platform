package io.github.ahrimjang.mail.common;

/** 공개 도구 사용 1회 기록 요청 — 도구 이름뿐이다(넣은 값은 보내지 않는다). */
public record ToolUseRequest(String tool) {
}
