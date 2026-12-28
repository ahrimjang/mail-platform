package io.github.ahrimjang.mail.core.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/**
 * API 키별 호출 상한 — 키당 분당 호출 수와 시간당 테스트 발송 수.
 *
 * <p>카운터는 프로세스 메모리에 둔다(고정 창). api 가 한 대라 충분하고, 재기동하면 초기화된다.
 * api 를 여러 대로 늘리면 대수만큼 느슨해지므로 그때는 DB 로 옮긴다(트랜잭셔널 발송의 상한과 같은 사정).
 */
@Component
public class ApiRateLimiter {

    static final int CALLS_PER_MINUTE = 60;
    static final int TEST_SENDS_PER_HOUR = 10;

    private record Window(long slot, int count) {
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public ApiRateLimiter() {
        this(Clock.systemUTC());
    }

    ApiRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 키의 일반 호출 한 번 — 분당 상한을 넘으면 예외. */
    public void acquireCall(Long keyId) {
        acquire("call:" + keyId, 60_000, CALLS_PER_MINUTE,
                "호출 한도를 넘었습니다(키당 분당 " + CALLS_PER_MINUTE + "회). 잠시 후 다시 시도해 주세요.");
    }

    /** 키의 테스트 발송 한 번 — 시간당 상한을 넘으면 예외. */
    public void acquireTestSend(Long keyId) {
        acquire("test:" + keyId, 3_600_000, TEST_SENDS_PER_HOUR,
                "테스트 발송 한도를 넘었습니다(키당 시간당 " + TEST_SENDS_PER_HOUR + "통).");
    }

    private void acquire(String key, long windowMillis, int limit, String message) {
        long slot = clock.millis() / windowMillis;
        boolean[] rejected = {false};
        // compute 는 키 단위로 원자적 — 동시 호출이 같은 창을 따로 세지 않는다
        windows.compute(key, (k, w) -> {
            if (w == null || w.slot() != slot) {
                return new Window(slot, 1);
            }
            if (w.count() >= limit) {
                rejected[0] = true;
                return w;
            }
            return new Window(slot, w.count() + 1);
        });
        if (rejected[0]) {
            throw new RateLimitExceededException(message);
        }
    }
}
