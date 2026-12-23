package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.PasswordHasher;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordChangeServiceTest {

    private static final String EMAIL = "me@example.com";
    private static final String IP = "203.0.113.9";

    @Mock private UserRepository users;
    @Mock private PasswordHasher hasher;
    @Mock private WorkspaceContext ctx;

    private final LoginAttemptGuard attempts = new LoginAttemptGuard();
    private PasswordChangeService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new PasswordChangeService(users, hasher, attempts, ctx);
        user = User.register(EMAIL, "old-hash", "나");
        lenient().when(ctx.currentUserEmail()).thenReturn(EMAIL);
        lenient().when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        lenient().when(hasher.matches("current-pass", "old-hash")).thenReturn(true);
    }

    @Test
    void withTheRightCurrentPassword_theNewOneIsStored() {
        when(hasher.hash("brand-new-pass")).thenReturn("new-hash");

        service.change("current-pass", "brand-new-pass", IP);

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        verify(users).save(user);
    }

    @Test
    void aWrongCurrentPassword_changesNothing() {
        assertThatThrownBy(() -> service.change("guess", "brand-new-pass", IP))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("현재 비밀번호");
        verify(users, never()).save(any());
    }

    @Test
    void repeatedWrongGuesses_lockLikeLogin() {
        for (int i = 0; i < LoginAttemptGuard.MAX_FAILURES_PER_ACCOUNT; i++) {
            assertThatThrownBy(() -> service.change("guess", "brand-new-pass", IP))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        // 잠긴 뒤에는 맞는 비밀번호로도 통과하지 못한다
        assertThatThrownBy(() -> service.change("current-pass", "brand-new-pass", IP))
                .isInstanceOf(TooManyLoginAttemptsException.class);
        verify(users, never()).save(any());
    }

    @Test
    void theNewPassword_mustBeLongEnough_andDifferent() {
        assertThatThrownBy(() -> service.change("current-pass", "short", IP))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("8자");
        assertThatThrownBy(() -> service.change("current-pass", "current-pass", IP))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("같아요");
        verify(users, never()).save(any());
    }

    @Test
    void aGoogleOnlyAccount_hasNoPasswordToChange() {
        User social = User.registerSocial(EMAIL, "나", "google", "sub-1");
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(social));

        assertThat(service.hasPassword()).isFalse();
        assertThatThrownBy(() -> service.change("anything", "brand-new-pass", IP))
                .isInstanceOf(IllegalStateException.class);
    }
}
