package io.github.ahrimjang.mail.common;

import java.util.List;

/**
 * 플랫폼 운영자 화면의 가입→결제 퍼널. 가입한 주(월요일 시작)별 코호트이고, 각 단계의 수는
 * "그 주에 가입한 워크스페이스 가운데 지금까지 그 단계에 도달한 수"다(그 주 안에 도달했다는 뜻이 아니다).
 *
 * @param weeks              최근 주부터
 * @param total              전체 기간 합계({@code weekStart} 는 null)
 * @param paidWorkspaces     지금 유료 플랜인 워크스페이스 수(운영자가 부여한 플랜 포함)
 * @param billedWorkspaces   그중 자동 결제 대상(셀프 결제로 시작) 수
 * @param monthlyRevenueKrw  자동 결제 대상의 월정액 합계 — 다음 갱신에 청구될 금액의 합
 */
public record OpsFunnelView(
        List<Week> weeks,
        Week total,
        long paidWorkspaces,
        long billedWorkspaces,
        long monthlyRevenueKrw,
        List<Week> byRef,    // 유입 경로별 누적 — 각 행의 weekStart 자리에 경로 이름(경로 없는 가입은 null)
        List<Week> byPurpose // 주 용도별 누적 — weekStart 자리에 용도(GROUP|SERVICE|NEWSLETTER, 정하지 않았으면 null)
) {
    /** byPurpose 도입 이전 시그니처 호환. */
    public OpsFunnelView(List<Week> weeks, Week total, long paidWorkspaces, long billedWorkspaces,
                         long monthlyRevenueKrw, List<Week> byRef) {
        this(weeks, total, paidWorkspaces, billedWorkspaces, monthlyRevenueKrw, byRef, List.of());
    }

    /** byRef 도입 이전 시그니처 호환. */
    public OpsFunnelView(List<Week> weeks, Week total, long paidWorkspaces, long billedWorkspaces,
                         long monthlyRevenueKrw) {
        this(weeks, total, paidWorkspaces, billedWorkspaces, monthlyRevenueKrw, List.of(), List.of());
    }

    /**
     * @param weekStart     그 주의 월요일(YYYY-MM-DD)
     * @param signups       가입(워크스페이스 생성)
     * @param verified      이메일 인증을 마친 계정이 있음
     * @param withContact   연락처 1건 이상
     * @param firstSend     발송 성공 1통 이상
     * @param graduated     누적 발송 200통 이상(워밍업 졸업)
     * @param cardRegistered 결제 카드 등록
     * @param paid          승인된 결제 1건 이상(유료 전환)
     * @param apiKeyIssued  API 키를 직접 발급함(예전 구독 키에서 옮겨 온 것은 세지 않는다)
     * @param subscribeApiUsed 구독 API 를 1회 이상 호출함
     * @param paidInterest  로그인 상태에서 유료 요금제 알림을 신청함(비로그인 신청은 워크스페이스를 몰라 여기 없다)
     */
    public record Week(String weekStart, long signups, long verified, long withContact,
                       long firstSend, long graduated, long cardRegistered, long paid,
                       long apiKeyIssued, long subscribeApiUsed, long paidInterest) {

        /** 세 칸(API 키·구독 API·유료 알림) 도입 이전 시그니처 호환. */
        public Week(String weekStart, long signups, long verified, long withContact,
                    long firstSend, long graduated, long cardRegistered, long paid) {
            this(weekStart, signups, verified, withContact, firstSend, graduated, cardRegistered, paid, 0, 0, 0);
        }
    }
}
