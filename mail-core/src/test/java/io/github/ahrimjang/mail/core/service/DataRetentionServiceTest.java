package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.RetentionRepository;
import io.github.ahrimjang.mail.core.service.DataRetentionService.Mode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataRetentionServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 22, 4, 30, 0, 0, ZONE);
    private static final Clock CLOCK = Clock.fixed(NOW.toInstant(), ZONE);
    private static final Instant CUTOFF = NOW.minusMonths(13).toInstant();   // 2025-11-22

    @Mock
    private RetentionRepository retention;

    private DataRetentionService service(Mode mode, int months) {
        return new DataRetentionService(retention, mode, months, CLOCK);
    }

    @Test
    void off_doesNothingAtAll() {
        service(Mode.OFF, 13).run();

        verifyNoInteractions(retention);
    }

    @Test
    void dryRun_countsWhatWouldGo_butDeletesNothing() {
        when(retention.countEventsBefore(CUTOFF)).thenReturn(120_000L);
        when(retention.countMessagesBefore(CUTOFF)).thenReturn(40_000L);

        var result = service(Mode.DRY_RUN, 13).run();

        assertThat(result.eligibleEvents()).isEqualTo(120_000L);
        assertThat(result.deletedEvents()).isZero();
        verify(retention, never()).deleteEventsBefore(any(), anyInt());
    }

    @Test
    void delete_removesInSmallBatches_untilNothingOlderIsLeft() {
        when(retention.countEventsBefore(CUTOFF)).thenReturn(12_000L);
        when(retention.deleteEventsBefore(CUTOFF, DataRetentionService.BATCH))
                .thenReturn(5_000, 5_000, 2_000);

        var result = service(Mode.DELETE, 13).run();

        assertThat(result.deletedEvents()).isEqualTo(12_000L);
        verify(retention, times(3)).deleteEventsBefore(CUTOFF, DataRetentionService.BATCH);
    }

    @Test
    void oneRunIsCapped_soAHugeBacklogIsSpreadOverSeveralNights() {
        when(retention.deleteEventsBefore(any(), anyInt())).thenReturn(DataRetentionService.BATCH);

        var result = service(Mode.DELETE, 13).run();

        assertThat(result.deletedEvents())
                .isEqualTo((long) DataRetentionService.BATCH * DataRetentionService.MAX_BATCHES);
        verify(retention, times(DataRetentionService.MAX_BATCHES)).deleteEventsBefore(any(), anyInt());
    }

    @Test
    void aZeroOrNegativeRetention_isReadAsOneMonth_neverAsDeleteEverything() {
        service(Mode.DELETE, 0).run();

        verify(retention).countEventsBefore(NOW.minusMonths(1).toInstant());
    }

    @Test
    void anUnknownModeValue_meansOff_notDelete() {
        assertThat(DataRetentionService.parseMode("delete")).isEqualTo(Mode.DELETE);
        assertThat(DataRetentionService.parseMode("dry-run")).isEqualTo(Mode.DRY_RUN);
        assertThat(DataRetentionService.parseMode("delte")).isEqualTo(Mode.OFF);
        assertThat(DataRetentionService.parseMode(null)).isEqualTo(Mode.OFF);
    }
}
