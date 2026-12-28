package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.FeatureInterestRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FeatureInterestServiceTest {

    private final FeatureInterestRepository repo = mock(FeatureInterestRepository.class);
    private final FeatureInterestService service = new FeatureInterestService(repo);

    @Test
    void aRequest_isStoredNormalized_withTheNoteFlattenedToOneLine() {
        when(repo.add(any())).thenReturn(true);

        assertThat(service.request("CHANGELOG", " Maker@Example.COM ", "깃허브 릴리스에\n적어요  ", "makers")).isTrue();

        ArgumentCaptor<FeatureInterestRepository.Entry> saved = ArgumentCaptor.forClass(FeatureInterestRepository.Entry.class);
        verify(repo).add(saved.capture());
        assertThat(saved.getValue().email()).isEqualTo("maker@example.com");
        assertThat(saved.getValue().note()).isEqualTo("깃허브 릴리스에 적어요");
        assertThat(saved.getValue().ref()).isEqualTo("makers");
    }

    @Test
    void aLongNote_isCut_andABlankOneIsDropped() {
        when(repo.add(any())).thenReturn(true);

        service.request("CHANGELOG", "a@example.com", "가".repeat(500), null);
        service.request("CHANGELOG", "b@example.com", "   ", "bad ref!");

        ArgumentCaptor<FeatureInterestRepository.Entry> saved = ArgumentCaptor.forClass(FeatureInterestRepository.Entry.class);
        verify(repo, org.mockito.Mockito.times(2)).add(saved.capture());
        assertThat(saved.getAllValues().get(0).note()).hasSize(FeatureInterestService.MAX_NOTE);
        assertThat(saved.getAllValues().get(1).note()).isNull();
        assertThat(saved.getAllValues().get(1).ref()).isNull();
    }

    @Test
    void theSameAddressAgain_isNotAnError() {
        when(repo.add(any())).thenReturn(false);

        assertThat(service.request("CHANGELOG", "a@example.com", null, null)).isFalse();
    }

    @Test
    void anUnknownFeature_orABadAddress_isRejected() {
        assertThatThrownBy(() -> service.request("ANYTHING", "a@example.com", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.request("CHANGELOG", "nope", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repo, never()).add(any());
    }

    @Test
    void onceTheListIsFull_noMoreAreTaken() {
        when(repo.count()).thenReturn((long) FeatureInterestService.MAX_ENTRIES);

        assertThatThrownBy(() -> service.request("CHANGELOG", "a@example.com", null, null))
                .isInstanceOf(IllegalStateException.class);
        verify(repo, never()).add(any());
    }
}
