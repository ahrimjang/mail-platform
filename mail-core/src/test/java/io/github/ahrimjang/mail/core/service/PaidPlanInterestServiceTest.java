package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.PaidInterestRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaidPlanInterestServiceTest {

    private final PaidInterestRepository repo = mock(PaidInterestRepository.class);

    @Test
    void aRequest_isStoredNormalized_withUnknownSourceAndBadRefDropped() {
        when(repo.add(any())).thenReturn(true);
        PaidPlanInterestService service = new PaidPlanInterestService(repo, false);

        boolean created = service.request(" Maker@Example.COM ", "PRO", 30_000, "ELSEWHERE", "bad ref!", 7L);

        assertThat(created).isTrue();
        ArgumentCaptor<PaidInterestRepository.Entry> saved = ArgumentCaptor.forClass(PaidInterestRepository.Entry.class);
        verify(repo).add(saved.capture());
        assertThat(saved.getValue().email()).isEqualTo("maker@example.com");
        assertThat(saved.getValue().plan()).isEqualTo("PRO");
        assertThat(saved.getValue().expectedMonthlySends()).isEqualTo(30_000);
        assertThat(saved.getValue().source()).isEqualTo("PRICING");
        assertThat(saved.getValue().ref()).isNull();
        assertThat(saved.getValue().workspaceId()).isEqualTo(7L);
    }

    @Test
    void theSameAddressAgain_isNotAnError() {
        when(repo.add(any())).thenReturn(false);

        assertThat(new PaidPlanInterestService(repo, false).request("a@example.com", "STANDARD", null, "LIMIT", "makers", null))
                .isFalse();
    }

    @Test
    void badInput_isRejected_beforeAnythingIsStored() {
        PaidPlanInterestService service = new PaidPlanInterestService(repo, false);

        assertThatThrownBy(() -> service.request("not-an-email", "PRO", null, "PRICING", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.request("a@example.com", "ENTERPRISE", null, "PRICING", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repo, never()).add(any());
    }

    @Test
    void onceTheListIsFull_noMoreAreTaken() {
        when(repo.count()).thenReturn((long) PaidPlanInterestService.MAX_ENTRIES);

        assertThatThrownBy(() -> new PaidPlanInterestService(repo, false).request("a@example.com", "PRO", null, "PRICING", null, null))
                .isInstanceOf(IllegalStateException.class);
        verify(repo, never()).add(any());
    }

    @Test
    void whenPaidPlansAreOpen_requestsAreNotTaken() {
        assertThatThrownBy(() -> new PaidPlanInterestService(repo, true).request("a@example.com", "PRO", null, "PRICING", null, null))
                .isInstanceOf(IllegalStateException.class);
        verify(repo, never()).add(any());
    }
}
