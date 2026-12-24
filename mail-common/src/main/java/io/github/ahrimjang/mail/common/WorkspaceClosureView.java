package io.github.ahrimjang.mail.common;

import java.time.Instant;

/**
 * 워크스페이스 탈퇴(삭제) 신청 상태.
 *
 * @param available   삭제 신청 기능이 열려 있는가(운영 설정 — 꺼져 있으면 화면이 카드를 숨긴다)
 * @param requested   탈퇴를 신청한 상태인가
 * @param requestedAt 신청 시각(신청하지 않았으면 null)
 * @param purgeAfter  이 시각까지 취소할 수 있다 — 이후 삭제 대상이 된다
 * @param requestedBy 신청한 관리자의 이메일
 * @param graceDays   유예 기간(일)
 * @param paidPlan    정기 결제 중인가 — 신청 화면이 "남은 기간은 환불되지 않는다" 확인을 받는다
 */
public record WorkspaceClosureView(boolean available, boolean requested, Instant requestedAt, Instant purgeAfter,
                                   String requestedBy, int graceDays, boolean paidPlan) {
}
