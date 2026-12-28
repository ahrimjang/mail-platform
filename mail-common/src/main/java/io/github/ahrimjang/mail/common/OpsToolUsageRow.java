package io.github.ahrimjang.mail.common;

/** 플랫폼 운영자 화면의 도구 사용 횟수 한 줄 — 도구·날짜(YYYY-MM-DD)·횟수. */
public record OpsToolUsageRow(String tool, String day, long uses) {
}
