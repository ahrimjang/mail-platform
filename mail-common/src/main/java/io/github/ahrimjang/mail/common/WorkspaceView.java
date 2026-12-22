package io.github.ahrimjang.mail.common;

import java.time.Instant;

/**
 * A tenant workspace as the admin console sees it. {@code monthlySent} 가 발송량
 * 과금의 청구 수치이고, plan/limit 필드는 사용량 카드가 잔여량을 그리는 재료다
 * (null 한도 = 무제한).
 */
public record WorkspaceView(
        Long id,
        String name,
        String plan,
        Long monthlySendLimit,
        Long contactLimit,
        Integer memberLimit,
        Integer sendRateCap,
        Integer sendRatePerSec,
        boolean billingRegistered,
        Instant createdAt,
        long memberCount,
        long monthlySent,
        /** 다음 자동 결제일("2027-01-22"). null = 자동 갱신 대상 아님(무료·수동 부여 플랜). */
        String nextBillingDate,
        /** 다음 결제일에 바꾸기로 예약된 플랜. null = 예약 없음, STARTER = 해지 예약. */
        String pendingPlan
) {
}
