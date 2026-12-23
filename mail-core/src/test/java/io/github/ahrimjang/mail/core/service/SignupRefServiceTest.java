package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.SignupRefRepository;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SignupRefServiceTest {

    private final SignupRefRepository refs = mock(SignupRefRepository.class);
    private final SignupRefService service = new SignupRefService(refs);

    @Test
    void aWellFormedRef_isRecordedAgainstTheNormalizedEmail() {
        service.record(" Me@Example.com ", "guide-group_notice");

        verify(refs).recordForNewWorkspace("me@example.com", "guide-group_notice");
    }

    @Test
    void anythingElse_isDroppedSilently() {
        assertThat(SignupRefService.sanitize("a".repeat(33))).isNull();
        assertThat(SignupRefService.sanitize("has space")).isNull();
        assertThat(SignupRefService.sanitize("<script>")).isNull();
        assertThat(SignupRefService.sanitize("한글")).isNull();
        assertThat(SignupRefService.sanitize("")).isNull();
        assertThat(SignupRefService.sanitize(null)).isNull();

        service.record("me@example.com", "bad value!");
        service.record("me@example.com", null);
        verify(refs, never()).recordForNewWorkspace(any(), any());
    }

    @Test
    void aStorageFailure_doesNotBreakTheSignup() {
        doThrow(new IllegalStateException("db down")).when(refs).recordForNewWorkspace(any(), any());

        assertThatCode(() -> service.record("me@example.com", "calc")).doesNotThrowAnyException();
    }
}
