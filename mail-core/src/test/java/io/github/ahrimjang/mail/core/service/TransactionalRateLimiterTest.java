package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Plan;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionalRateLimiterTest {

    private final AtomicLong now = new AtomicLong(Instant.parse("2026-12-22T01:00:00Z").toEpochMilli());
    private final Clock clock = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(now.get()); }
        @Override public long millis() { return now.get(); }
    };
    private final TransactionalRateLimiter limiter = new TransactionalRateLimiter(clock);

    @Test
    void theCapIsPerWorkspace_andResetsWithTheNextMinute() {
        for (int i = 0; i < 30; i++) {
            limiter.acquire(1L, Plan.STARTER);
        }
        assertThatThrownBy(() -> limiter.acquire(1L, Plan.STARTER))
                .isInstanceOf(RateLimitExceededException.class);
        // 다른 워크스페이스는 영향이 없다
        assertThatCode(() -> limiter.acquire(2L, Plan.STARTER)).doesNotThrowAnyException();

        now.addAndGet(60_000);
        assertThatCode(() -> limiter.acquire(1L, Plan.STARTER)).doesNotThrowAnyException();
    }

    @Test
    void higherPlansGetProportionallyMore_andUncappedPlansAreNotLimited() {
        for (int i = 0; i < 120; i++) {
            limiter.acquire(1L, Plan.STANDARD);
        }
        assertThatThrownBy(() -> limiter.acquire(1L, Plan.STANDARD))
                .isInstanceOf(RateLimitExceededException.class);

        for (int i = 0; i < 1_000; i++) {
            limiter.acquire(3L, Plan.ENTERPRISE);
        }
    }
}
