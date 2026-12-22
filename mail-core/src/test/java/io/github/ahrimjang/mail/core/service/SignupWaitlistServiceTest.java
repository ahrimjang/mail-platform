package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.WaitlistRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupWaitlistServiceTest {

    @Mock
    private WaitlistRepository waitlist;
    @Mock
    private WorkspaceRepository workspaces;

    private SignupWaitlistService withCap(int cap) {
        return new SignupWaitlistService(waitlist, workspaces, cap);
    }

    @Test
    void signupIsOpen_whenThereIsNoCap_orRoomIsLeft() {
        assertThat(withCap(0).isSignupOpen()).isTrue();

        when(workspaces.count()).thenReturn(9L);
        assertThat(withCap(10).isSignupOpen()).isTrue();
    }

    @Test
    void signupIsClosed_onceTheCapIsReached() {
        when(workspaces.count()).thenReturn(10L);

        assertThat(withCap(10).isSignupOpen()).isFalse();
    }

    @Test
    void whenFull_theEmailIsStoredNormalized() {
        when(workspaces.count()).thenReturn(10L);

        withCap(10).join("  Visitor@Example.com ");

        verify(waitlist).add("visitor@example.com");
    }

    @Test
    void applyingTwice_isNotAnError_soTheResponseNeverRevealsWhoIsOnTheList() {
        when(workspaces.count()).thenReturn(10L);
        when(waitlist.add("visitor@example.com")).thenReturn(false);   // 이미 있는 주소

        withCap(10).join("visitor@example.com");

        verify(waitlist).add("visitor@example.com");
    }

    @Test
    void malformedAndDisposableAddresses_areRejectedBeforeAnythingIsStored() {
        SignupWaitlistService service = withCap(10);

        assertThatThrownBy(() -> service.join("not-an-email")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.join(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.join("someone@mailinator.com"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("일회용");

        verifyNoInteractions(waitlist);
    }

    @Test
    void whenSignupIsOpen_theVisitorIsSentToSignUpInstead() {
        when(workspaces.count()).thenReturn(3L);

        assertThatThrownBy(() -> withCap(10).join("visitor@example.com"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("가입");
        verify(waitlist, never()).add(any());
    }

    @Test
    void theListStopsGrowing_atItsCeiling() {
        when(workspaces.count()).thenReturn(10L);
        when(waitlist.count()).thenReturn((long) SignupWaitlistService.MAX_ENTRIES);

        assertThatThrownBy(() -> withCap(10).join("visitor@example.com"))
                .isInstanceOf(IllegalStateException.class);
        verify(waitlist, never()).add(any());
    }
}
