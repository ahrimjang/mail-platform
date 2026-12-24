package io.github.ahrimjang.mail.common;

/** 주 용도 저장 요청 — purpose 가 null 이면 "정하지 않음"(건너뛰기). */
public record WorkspacePurposeRequest(String purpose) {
}
