package io.github.ahrimjang.mail.common;

/** 유료 요금제 공개 전 알림 신청 요청. plan: STANDARD | PRO | MORE, source: PRICING | SETTINGS | LIMIT. */
public record PaidInterestRequest(String email, String plan, Integer expectedMonthlySends, String source, String ref) {
}
