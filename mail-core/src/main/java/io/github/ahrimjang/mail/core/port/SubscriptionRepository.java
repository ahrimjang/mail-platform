package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.core.domain.Subscription;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 구독 청구 주기 저장소 포트. 상태 전이는 전부 원자적 조건부 UPDATE 다 —
 * boolean 을 돌려주는 메서드는 "내가 그 전이의 승자인가"를 뜻한다.
 */
public interface SubscriptionRepository {

    Optional<Subscription> find(Long workspaceId);

    /** 새 주기 시작(상향 결제 직후) — 있으면 덮어쓴다(실패 횟수·claim 초기화). */
    void start(Long workspaceId, LocalDate periodDue);

    /** 자동 청구 대상에서 뺀다(무료 전환·운영자 수동 변경). */
    void delete(Long workspaceId);

    /** 무료 플랜인데 남아 있는 행 정리 — 다시 유료가 됐을 때 옛 주기로 청구되지 않게. */
    int deleteForFreePlans();

    /**
     * 오늘 청구를 시도할 구독 — 시도일이 됐고, 다른 워커가 쥐고 있지 않은(또는
     * claim 이 {@code staleBefore} 보다 오래된) 것.
     */
    List<Subscription> findDue(LocalDate today, Instant staleBefore, int limit);

    /**
     * 청구 claim. 조회한 그 상태(주기·시도 차수) 그대로일 때만 잡힌다 —
     * 워커가 여럿이어도 한 시도는 한 워커만 수행한다.
     */
    boolean claim(Subscription seen, LocalDate today, Instant now, Instant staleBefore);

    /** 청구 성공 — 주기를 {@code nextDue} 로 넘기고 claim 을 푼다. */
    boolean advance(Subscription seen, LocalDate nextDue);

    /**
     * 청구 거절 — 실패 횟수를 올리고 다음 시도일을 잡는다({@code null} = 재시도 소진).
     * {@code graceUntil} 은 재시도를 다 썼을 때의 유예 마지막 날 — 이미 유예 중이면 기존 값을 지킨다
     * (카드를 바꿔 다시 거절돼도 유예가 늘어나지 않는다).
     */
    boolean recordFailure(Subscription seen, LocalDate nextAttemptAt, LocalDate graceUntil);

    /** 결제가 밀린 구독을 지금 다시 시도하게 한다(카드 교체 직후). 밀려 있지 않으면 false. */
    boolean makeDueNow(Subscription seen, LocalDate today);

    /** 유예가 끝난 구독 — 재시도를 다 썼고 유예 마지막 날이 지났다. */
    List<Subscription> findGraceExpired(LocalDate today, int limit);

    /** 유예 만료 처리의 claim — 여전히 유예 만료 상태일 때만 행을 지운다. 지운 쪽이 승자. */
    boolean deleteIfGraceExpired(Subscription seen, LocalDate today);

    /** 다음 결제일에 적용할 플랜을 예약한다({@code null} = 예약 취소). 구독이 없으면 false. */
    boolean setPendingPlan(Long workspaceId, io.github.ahrimjang.mail.core.domain.Plan pendingPlan);

    /** 예약 적용일이 된 구독 — 예약이 있고 결제일이 됐다. */
    List<Subscription> findPendingDue(LocalDate today, int limit);

    /** 유료 간 하향 예약의 적용 claim — 그 예약이 그대로 있을 때만 지운다. 지운 쪽이 승자. */
    boolean clearPendingPlan(Subscription seen);

    /** 해지 예약의 적용 claim — 해지 예약이 그대로 있고 결제일이 됐을 때만 구독 행을 지운다. */
    boolean deleteIfCancelDue(Subscription seen, LocalDate today);

    /** 결제가 밀린 워크스페이스 전체 — 운영자 화면용. */
    List<Subscription> findPastDue();

    /** 결과를 알 수 없는 실패(통신 장애) — 상태는 그대로 두고 claim 만 푼다. */
    void release(Subscription seen);
}
