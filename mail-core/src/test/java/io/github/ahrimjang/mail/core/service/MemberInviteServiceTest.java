package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.AcceptInviteRequest;
import io.github.ahrimjang.mail.common.InviteMemberRequest;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.MemberAccessRepository;
import io.github.ahrimjang.mail.core.port.MemberAccessRepository.Invite;
import io.github.ahrimjang.mail.core.port.PasswordHasher;
import io.github.ahrimjang.mail.core.port.TokenService;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberInviteServiceTest {

    private static final long WS = 7L;

    @Mock private MemberAccessRepository members;
    @Mock private MemberAccessService access;
    @Mock private UserRepository users;
    @Mock private WorkspaceRepository workspaces;
    @Mock private PlanLimits planLimits;
    @Mock private PasswordHasher hasher;
    @Mock private TokenService tokens;
    @Mock private MailSender sender;
    @Mock private WorkspaceContext ctx;

    private MemberInviteService service;

    @BeforeEach
    void setUp() {
        service = new MemberInviteService(members, access, users, workspaces, planLimits, hasher, tokens,
                sender, ctx, "https://console.example");
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        lenient().when(ctx.isAdmin()).thenReturn(true);
        lenient().when(ctx.currentUserEmail()).thenReturn("admin@acme.io");
        Workspace workspace = Workspace.of("Acme");
        workspace.setId(WS);
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(workspace));
        lenient().when(planLimits.planOf(WS)).thenReturn(Plan.STANDARD);   // 멤버 3명
        lenient().when(members.findInviteByToken(anyString())).thenAnswer(inv -> Optional.of(
                invite(inv.getArgument(0), "new@acme.io", Instant.now().plus(Duration.ofDays(7)), null)));
    }

    private static Invite invite(String token, String email, Instant expiresAt, Instant acceptedAt) {
        return new Invite(1L, WS, email, "OPERATOR", "admin@acme.io", Instant.now(), expiresAt, acceptedAt);
    }

    private User member(long id, String email, String role) {
        User u = mock(User.class);
        lenient().when(u.getId()).thenReturn(id);
        lenient().when(u.getEmail()).thenReturn(email);
        lenient().when(u.getRole()).thenReturn(role);
        lenient().when(u.getWorkspaceId()).thenReturn(WS);
        lenient().when(users.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    // ── 초대 ─────────────────────────────────────────────────────────────

    @Test
    void inviting_storesAOneWeekToken_andMailsTheAcceptLink() throws Exception {
        when(users.countByWorkspaceId(WS)).thenReturn(1L);

        service.invite(new InviteMemberRequest("New@Acme.io", "OPERATOR"));

        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Instant> now = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> expires = ArgumentCaptor.forClass(Instant.class);
        verify(members).saveInvite(eq(WS), eq("new@acme.io"), eq("OPERATOR"), token.capture(),
                eq("admin@acme.io"), now.capture(), expires.capture());
        assertThat(token.getValue()).hasSize(64);
        assertThat(Duration.between(now.getValue(), expires.getValue())).isEqualTo(Duration.ofDays(7));
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq("new@acme.io"), anyString(), body.capture(), any(), any(), any());
        assertThat(body.getValue()).contains("https://console.example/accept-invite?token=" + token.getValue());
    }

    @Test
    void theMemberLimit_isCheckedAtInviteTime_countingPendingInvitesToo() {
        // 스탠다드 3명 — 활성 2명 + 대기 초대 1건이면 자리가 없다
        when(users.countByWorkspaceId(WS)).thenReturn(2L);
        when(members.countPendingInvites(eq(WS), any())).thenReturn(1L);

        assertThatThrownBy(() -> service.invite(new InviteMemberRequest("new@acme.io", "OPERATOR")))
                .isInstanceOf(PlanLimitExceededException.class)
                .hasMessageContaining("3명");
        verify(members, never()).saveInvite(any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(sender);
    }

    @Test
    void deactivatedMembers_freeTheirSeat() {
        when(users.countByWorkspaceId(WS)).thenReturn(3L);
        when(members.deactivatedUserIds(WS)).thenReturn(Set.of(9L));   // 3명 중 1명 비활성 → 활성 2명

        service.invite(new InviteMemberRequest("new@acme.io", "OPERATOR"));

        verify(members).saveInvite(eq(WS), eq("new@acme.io"), any(), any(), any(), any(), any());
    }

    @Test
    void anAddressThatAlreadyHasAnAccount_cannotBeInvited() {
        when(users.existsByEmail("taken@acme.io")).thenReturn(true);

        assertThatThrownBy(() -> service.invite(new InviteMemberRequest("taken@acme.io", "OPERATOR")))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(sender);
    }

    @Test
    void invitesAreCappedPerHour_soTheFormCannotFloodInboxes() {
        when(users.countByWorkspaceId(WS)).thenReturn(1L);
        when(members.countInvitesSince(eq(WS), any())).thenReturn((long) MemberInviteService.INVITES_PER_HOUR);

        assertThatThrownBy(() -> service.invite(new InviteMemberRequest("new@acme.io", "OPERATOR")))
                .isInstanceOf(RateLimitExceededException.class);
        verifyNoInteractions(sender);
    }

    @Test
    void onlyAdminsInvite() {
        when(ctx.isAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.invite(new InviteMemberRequest("new@acme.io", "OPERATOR")))
                .isInstanceOf(ForbiddenException.class);
    }

    // ── 수락 ─────────────────────────────────────────────────────────────

    @Test
    void accepting_createsAVerifiedMemberOfThatWorkspace_andLogsThemIn() {
        when(members.markInviteAccepted(eq("tok"), any())).thenReturn(true);
        when(hasher.hash("s3cretpass")).thenReturn("hashed");
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokens.issue(any(), any())).thenReturn("jwt");

        var response = service.accept(new AcceptInviteRequest("tok", "s3cretpass", "지민"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("new@acme.io");
        assertThat(saved.getValue().getWorkspaceId()).isEqualTo(WS);
        assertThat(saved.getValue().getRole()).isEqualTo("OPERATOR");
        assertThat(saved.getValue().isEmailVerified()).isTrue();   // 링크가 메일로 갔다 = 소유 확인
        assertThat(response.token()).isEqualTo("jwt");
        assertThat(response.workspaceName()).isEqualTo("Acme");
    }

    @Test
    void aTokenIsSingleUse_theLoserOfARaceGetsNoAccount() {
        when(members.markInviteAccepted(eq("tok"), any())).thenReturn(false);   // 다른 요청이 먼저 수락

        assertThatThrownBy(() -> service.accept(new AcceptInviteRequest("tok", "s3cretpass", null)))
                .isInstanceOf(NoSuchElementException.class);
        verify(users, never()).save(any());
    }

    @Test
    void expiredOrUsedLinks_areRefused() {
        when(members.findInviteByToken("old")).thenReturn(Optional.of(
                invite("old", "new@acme.io", Instant.now().minusSeconds(1), null)));
        when(members.findInviteByToken("used")).thenReturn(Optional.of(
                invite("used", "new@acme.io", Instant.now().plus(Duration.ofDays(1)), Instant.now())));
        when(members.findInviteByToken("none")).thenReturn(Optional.empty());

        for (String token : List.of("old", "used", "none")) {
            assertThatThrownBy(() -> service.accept(new AcceptInviteRequest(token, "s3cretpass", null)))
                    .isInstanceOf(NoSuchElementException.class);
            assertThatThrownBy(() -> service.preview(token)).isInstanceOf(NoSuchElementException.class);
        }
        verify(users, never()).save(any());
    }

    @Test
    void aShortPassword_isRejectedBeforeTheTokenIsSpent() {
        assertThatThrownBy(() -> service.accept(new AcceptInviteRequest("tok", "short", null)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(members, never()).markInviteAccepted(any(), any());
    }

    // ── 비활성화 ──────────────────────────────────────────────────────────

    @Test
    void deactivating_recordsIt_andRefreshesTheBlockListAtOnce() {
        member(5L, "op@acme.io", "OPERATOR");

        service.deactivate(5L);

        verify(members).deactivate(eq(5L), eq(WS), eq("op@acme.io"), eq("admin@acme.io"), any());
        verify(access).reload();
    }

    @Test
    void youCannotDeactivateYourself() {
        member(1L, "admin@acme.io", "ADMIN");

        assertThatThrownBy(() -> service.deactivate(1L)).isInstanceOf(IllegalStateException.class);
        verify(members, never()).deactivate(any(), any(), any(), any(), any());
    }

    @Test
    void theLastActiveAdmin_cannotBeDeactivated() {
        User other = member(2L, "boss@acme.io", "ADMIN");
        User inactiveAdmin = member(3L, "gone@acme.io", "ADMIN");
        when(users.findByWorkspaceId(WS)).thenReturn(List.of(other, inactiveAdmin));
        when(members.deactivatedUserIds(WS)).thenReturn(Set.of(3L));   // 남은 활성 관리자는 boss 하나

        assertThatThrownBy(() -> service.deactivate(2L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("마지막 관리자");
    }

    @Test
    void membersOfAnotherWorkspace_areNotFound() {
        User foreign = mock(User.class);
        when(foreign.getWorkspaceId()).thenReturn(99L);
        when(users.findById(8L)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.deactivate(8L)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void reactivating_needsAFreeSeat() {
        member(5L, "op@acme.io", "OPERATOR");
        when(members.deactivatedUserIds(WS)).thenReturn(Set.of(5L));
        when(users.countByWorkspaceId(WS)).thenReturn(4L);   // 활성 3명 = 스탠다드 한도

        assertThatThrownBy(() -> service.reactivate(5L)).isInstanceOf(PlanLimitExceededException.class);
        verify(members, never()).reactivate(any(), any());
    }
}
