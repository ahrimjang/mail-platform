package io.github.ahrimjang.mail.core.domain;

import java.time.LocalDate;

/**
 * 유료 구독의 청구 주기 상태 한 줄 — 셀프서비스 결제로 시작된 워크스페이스에만 있다.
 *
 * @param periodDue      이번에 갱신(청구)해야 하는 날. 청구 성공 시 한 달 뒤로 넘어간다
 * @param nextAttemptAt  다음 청구 시도일. null = 자동 재시도를 다 썼다
 * @param failedAttempts 이번 주기에서 거절된 횟수 — 주문번호의 시도 차수이기도 하다
 * @param graceUntil     유예 마지막 날(재시도 소진 뒤에만 값이 있다). 지나면 무료 플랜으로 내려간다
 */
public record Subscription(Long workspaceId, LocalDate periodDue, LocalDate nextAttemptAt,
                           int failedAttempts, LocalDate graceUntil) {

    /** 결제가 밀려 있다 — 이번 주기 청구가 한 번 이상 거절됐고 아직 결제되지 않았다. */
    public boolean isPastDue() {
        return failedAttempts > 0;
    }
}
