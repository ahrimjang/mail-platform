package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.IssuedApiKeyView;
import io.github.ahrimjang.mail.core.port.ApiKeyRepository;
import io.github.ahrimjang.mail.core.port.ApiKeyRepository.ApiKey;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApiKeyServiceTest {

    private static final long WS = 7L;

    @Mock private ApiKeyRepository keys;
    @Mock private UserRepository users;
    @Mock private WorkspaceContext ctx;

    private ApiKeyService service;

    @BeforeEach
    void setUp() {
        service = new ApiKeyService(keys, users, ctx, false);
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        lenient().when(ctx.currentUserEmail()).thenReturn("admin@example.com");
        lenient().when(ctx.isAdmin()).thenReturn(true);
        lenient().when(users.findByEmail(anyString())).thenReturn(Optional.empty());
    }

    private ApiKey stored(String scopes) {
        return new ApiKey(3L, WS, "가입 폼", "opk_12345678", scopes, null, null, false, Instant.now(), null, null);
    }

    @Test
    void theHash_matchesWhatTheMigrationComputes() {
        // V53 의 encode(sha256(convert_to(api_key, 'UTF8')), 'hex') 와 같은 값이어야 옮겨 온 키가 계속 통한다
        assertThat(ApiKeyService.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void aKeyWithTheScope_isAccepted_andItsUseIsNoted() {
        when(keys.findActiveByHash(ApiKeyService.hash("opk_good"))).thenReturn(Optional.of(stored("subscribe")));

        var principal = service.authenticate("  opk_good ", ApiKeyService.SUBSCRIBE);

        assertThat(principal.workspaceId()).isEqualTo(WS);
        verify(keys).touchLastUsed(eq(3L), any());
    }

    @Test
    void aMissingOrUnknownKey_isRejectedWithTheSameMessage() {
        when(keys.findActiveByHash(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.authenticate(null, ApiKeyService.SUBSCRIBE))
                .isInstanceOf(InvalidApiKeyException.class).hasMessage("유효하지 않은 API 키입니다.");
        assertThatThrownBy(() -> service.authenticate("opk_nope", ApiKeyService.SUBSCRIBE))
                .isInstanceOf(InvalidApiKeyException.class).hasMessage("유효하지 않은 API 키입니다.");
    }

    @Test
    void aKeyWithoutTheScope_isRejected_withTheReason() {
        when(keys.findActiveByHash(anyString())).thenReturn(Optional.of(stored("subscribe")));

        assertThatThrownBy(() -> service.authenticate("opk_good", ApiKeyService.DRAFT))
                .isInstanceOf(InvalidApiKeyException.class).hasMessageContaining("draft");
        verify(keys, never()).touchLastUsed(any(), any());
    }

    @Test
    void theSendScope_doesNotWork_whileThePlatformSwitchIsOff() {
        when(keys.findActiveByHash(anyString())).thenReturn(Optional.of(stored("draft,send")));

        assertThatThrownBy(() -> service.authenticate("opk_good", ApiKeyService.SEND))
                .isInstanceOf(InvalidApiKeyException.class);
        assertThatThrownBy(() -> service.issue("에이전트", List.of("draft", "send")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(keys, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aNewKey_defaultsToSubscribeOnly_andOnlyItsHashIsStored() {
        when(keys.countActive(WS)).thenReturn(0L);
        when(keys.insert(eq(WS), eq("가입 폼"), anyString(), anyString(), eq("subscribe"), any())).thenReturn(9L);
        when(keys.findActiveByWorkspace(WS)).thenReturn(List.of(
                new ApiKey(9L, WS, "가입 폼", "opk_abcdefgh", "subscribe", null, null, false, Instant.now(), null, null)));

        IssuedApiKeyView issued = service.issue(" 가입 폼 ", null);

        ArgumentCaptor<String> prefix = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(keys).insert(eq(WS), eq("가입 폼"), prefix.capture(), hash.capture(), eq("subscribe"), any());
        assertThat(issued.key()).startsWith("opk_").hasSize(52);
        assertThat(prefix.getValue()).isEqualTo(issued.key().substring(0, 12));
        assertThat(hash.getValue()).isEqualTo(ApiKeyService.hash(issued.key())).doesNotContain(issued.key());
        assertThat(issued.info().scopes()).containsExactly("subscribe");
    }

    @Test
    void scopes_areValidated_andStoredInAFixedOrder() {
        when(keys.countActive(WS)).thenReturn(0L);
        when(keys.insert(any(), any(), any(), any(), any(), any())).thenReturn(9L);
        when(keys.findActiveByWorkspace(WS)).thenReturn(List.of(
                new ApiKey(9L, WS, "에이전트", "opk_abcdefgh", "read,draft", null, null, false, Instant.now(), null, null)));

        service.issue("에이전트", List.of("DRAFT", "read", "draft"));
        verify(keys).insert(eq(WS), eq("에이전트"), anyString(), anyString(), eq("read,draft"), any());

        assertThatThrownBy(() -> service.issue("x", List.of("admin"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theSixthKey_isRefused() {
        when(keys.countActive(WS)).thenReturn(5L);

        assertThatThrownBy(() -> service.issue("하나 더", null)).isInstanceOf(IllegalStateException.class);
        verify(keys, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void onlyAdmins_manageKeys() {
        when(ctx.isAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.list()).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.issue("x", null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.revoke(1L)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void revokingAnotherWorkspacesKey_looksLikeNotFound() {
        when(keys.revoke(eq(WS), eq(99L), any())).thenReturn(false);

        assertThatThrownBy(() -> service.revoke(99L)).isInstanceOf(java.util.NoSuchElementException.class);
    }
}
