package io.github.ahrimjang.mail.common;

/**
 * 플랜 변경 요청의 결과 — 셋 중 하나다.
 * <ul>
 *   <li>상향: 즉시 결제·적용 — {@code receipt} 에 영수증</li>
 *   <li>유료 구독의 하향·해지: 다음 결제일로 예약 — {@code scheduledPlan}·{@code effectiveDate}</li>
 *   <li>그 밖의 하향(자동 결제 대상이 아닌 플랜): 즉시 적용 — 세 필드 모두 null</li>
 * </ul>
 *
 * @param effectiveDate 예약이 적용되는 날(YYYY-MM-DD) — 이미 낸 주기가 끝나는 다음 결제일
 */
public record PlanChangeResult(PaymentView receipt, String scheduledPlan, String effectiveDate) {
}
