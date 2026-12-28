package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.ToolUsageRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ToolUsageServiceTest {

    private final ToolUsageRepository repo = mock(ToolUsageRepository.class);

    @Test
    void aKnownTool_isCountedOnTheKoreanDate() {
        // UTC 로는 12월 27일 밤이지만 한국 날짜로는 28일이다
        ToolUsageService service = new ToolUsageService(repo, Clock.fixed(Instant.parse("2026-12-27T16:00:00Z"), ZoneOffset.UTC));

        assertThat(service.record("list-cleaner")).isTrue();

        verify(repo).increment("list-cleaner", LocalDate.of(2026, 12, 28));
    }

    @Test
    void anUnknownName_isIgnored() {
        ToolUsageService service = new ToolUsageService(repo, Clock.systemUTC());

        assertThat(service.record("anything-else")).isFalse();
        assertThat(service.record(null)).isFalse();

        verify(repo, never()).increment(any(), any());
    }
}
