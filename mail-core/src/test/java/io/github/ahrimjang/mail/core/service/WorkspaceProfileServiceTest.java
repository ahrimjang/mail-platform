package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.WorkspaceProfileView;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkspaceProfileServiceTest {

    private static final long WS = 7L;

    private final WorkspaceProfileRepository profiles = mock(WorkspaceProfileRepository.class);
    private final WorkspaceContext ctx = mock(WorkspaceContext.class);
    private final WorkspaceProfileService service = new WorkspaceProfileService(profiles, ctx);

    @BeforeEach
    void setUp() {
        when(ctx.currentWorkspaceId()).thenReturn(WS);
        when(ctx.isAdmin()).thenReturn(true);
        when(profiles.find(WS)).thenReturn(new WorkspaceProfileView(true, "SERVICE", false, 0, false));
    }

    @Test
    void aKnownPurpose_isStoredInUpperCase() {
        service.update(" service ");
        verify(profiles).save(WS, "SERVICE");
    }

    @Test
    void skipping_isStoredAsUndecided_soItIsNotAskedAgain() {
        service.update(null);
        service.update("  ");
        verify(profiles, org.mockito.Mockito.times(2)).save(WS, null);
    }

    @Test
    void anUnknownPurpose_isRejected() {
        assertThatThrownBy(() -> service.update("SPAM")).isInstanceOf(IllegalArgumentException.class);
        verify(profiles, never()).save(any(), any());
    }

    @Test
    void onlyAdmins_canChangeIt() {
        when(ctx.isAdmin()).thenReturn(false);
        assertThatThrownBy(() -> service.update("GROUP")).isInstanceOf(ForbiddenException.class);
        verify(profiles, never()).save(any(), any());
    }
}
