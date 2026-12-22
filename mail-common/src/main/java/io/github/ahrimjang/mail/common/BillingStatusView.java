package io.github.ahrimjang.mail.common;

/**
 * 워크스페이스의 정기결제 상태 — 콘솔 상단 배너의 재료.
 *
 * @param status        ACTIVE(정상) | PAST_DUE(이번 주기 결제가 거절돼 밀려 있음) | null(자동 갱신 대상 아님)
 * @param nextBillingDate 이번 주기의 갱신일(YYYY-MM-DD)
 * @param nextRetryDate 다음 자동 재시도일. PAST_DUE 인데 null 이면 재시도를 다 썼다(유예 중)
 * @param graceUntil    유예 마지막 날 — 이날까지 결제되지 않으면 무료 플랜으로 전환
 */
public record BillingStatusView(String status, String nextBillingDate, String nextRetryDate, String graceUntil) {
}
