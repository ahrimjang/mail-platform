package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Plan;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 트랜잭셔널 발송의 워크스페이스당 분당 호출 상한.
 *
 * <p>캠페인의 워밍업 상한(1건당 50명)에 대응하는 트랜잭셔널 쪽 장치다. 호출 한 번이 한 통이라
 * 수신자 수 대신 호출 빈도를 플랜 발송 속도 수준으로 맞추고, 월 한도 검사와 함께 쓴다.
 *
 * <p>상한 = 플랜 발송 속도 상한(건/초) × {@value #SECONDS_OF_BUDGET} — 스타터 30, 스탠다드 120,
 * 프로 300 (분당). 상한이 없는 플랜(엔터프라이즈)은 제한하지 않는다.
 *
 * <p>카운터는 프로세스 메모리에 둔다(고정 1분 창). api 가 한 대라 충분하고, 재기동 시
 * 초기화돼도 월 한도 검사가 그대로 남아 있다. api 를 여러 대로 늘리면 대수만큼 느슨해지므로
 * 그때는 Postgres 토큰버킷(발송 속도 제한과 같은 방식)으로 옮긴다.
 */
@Component
public class TransactionalRateLimiter {

    static final int SECONDS_OF_BUDGET = 6;

    private record Window(long minute, int count) {
    }

    private final ConcurrentHashMap<Long, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public TransactionalRateLimiter() {
        this(Clock.systemUTC());
    }

    TransactionalRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 이번 호출을 창에 넣는다. 상한을 넘으면 넣지 않고 예외. */
    public void acquire(Long workspaceId, Plan plan) {
        Integer cap = plan.sendRateCap();
        if (cap == null) {
            return;
        }
        int perMinute = cap * SECONDS_OF_BUDGET;
        long minute = clock.millis() / 60_000;
        boolean[] rejected = {false};
        // compute 는 키 단위로 원자적 — 동시 호출이 같은 창을 따로 세지 않는다
        windows.compute(workspaceId, (id, w) -> {
            if (w == null || w.minute() != minute) {
                return new Window(minute, 1);
            }
            if (w.count() >= perMinute) {
                rejected[0] = true;
                return w;
            }
            return new Window(minute, w.count() + 1);
        });
        if (rejected[0]) {
            throw new RateLimitExceededException(String.format(
                    "트랜잭셔널 발송은 분당 %,d건까지 보낼 수 있어요(%s 플랜). 잠시 뒤 다시 시도해주세요.",
                    perMinute, plan.name()));
        }
    }
}
