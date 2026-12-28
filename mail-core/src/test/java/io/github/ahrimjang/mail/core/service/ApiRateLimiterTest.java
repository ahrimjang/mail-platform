package io.github.ahrimjang.mail.core.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiRateLimiterTest {

    private static Clock at(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    @Test
    void theSixtyFirstCallInAMinute_isRejected_perKey() {
        ApiRateLimiter limiter = new ApiRateLimiter(at("2026-12-28T00:00:10Z"));
        for (int i = 0; i < ApiRateLimiter.CALLS_PER_MINUTE; i++) {
            limiter.acquireCall(1L);
        }
        assertThatThrownBy(() -> limiter.acquireCall(1L)).isInstanceOf(RateLimitExceededException.class);
        // 다른 키는 자기 창을 쓴다
        assertThatCode(() -> limiter.acquireCall(2L)).doesNotThrowAnyException();
    }

    @Test
    void testSends_haveTheirOwnHourlyLimit() {
        ApiRateLimiter limiter = new ApiRateLimiter(at("2026-12-28T00:00:10Z"));
        for (int i = 0; i < ApiRateLimiter.TEST_SENDS_PER_HOUR; i++) {
            limiter.acquireTestSend(1L);
        }
        assertThatThrownBy(() -> limiter.acquireTestSend(1L)).isInstanceOf(RateLimitExceededException.class);
        // 일반 호출 한도와는 따로 센다
        assertThatCode(() -> limiter.acquireCall(1L)).doesNotThrowAnyException();
    }
}
