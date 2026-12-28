package io.github.ahrimjang.mail.common;

/** 알림 신청 결과 — created 가 false 면 이미 신청한 주소(오류가 아니다). */
public record PaidInterestResult(boolean created) {
}
