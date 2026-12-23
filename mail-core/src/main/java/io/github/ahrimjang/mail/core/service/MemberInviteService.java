package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.AcceptInviteRequest;
import io.github.ahrimjang.mail.common.AuthResponse;
import io.github.ahrimjang.mail.common.InviteMemberRequest;
import io.github.ahrimjang.mail.common.InviteView;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * 멤버 초대와 비활성화.
 *
 * <p><b>초대</b>: 관리자가 이메일과 역할을 정해 초대하면 링크가 메일로 가고, 본인이 그 링크에서
 * 비밀번호를 정해 합류한다. 토큰은 한 번만 쓰이고 {@value #VALID_DAYS}일 뒤 만료된다. 플랜의 멤버
 * 한도는 <b>초대 시점</b>에 본다 — 활성 멤버 + 대기 중인 초대가 한도를 넘지 않아야 한다(수락할 때
 * 가서 자리가 없다고 하지 않는다). 초대 메일은 남의 주소로 가는 통로라 워크스페이스당
 * 시간당 {@value #INVITES_PER_HOUR}건으로 묶는다.
 *
 * <p><b>비활성화</b>: 로그인과 API 접근을 막되 계정과 그 사람이 남긴 기록은 그대로 둔다. 비활성 멤버는
 * 멤버 한도에서 빠진다. 자기 자신과 마지막 활성 관리자는 비활성화할 수 없다.
 */
@Service
public class MemberInviteService {

    private static final Logger log = LoggerFactory.getLogger(MemberInviteService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    static final int VALID_DAYS = 7;
    static final int INVITES_PER_HOUR = 20;

    private final MemberAccessRepository members;
    private final MemberAccessService access;
    private final UserRepository users;
    private final WorkspaceRepository workspaces;
    private final PlanLimits planLimits;
    private final PasswordHasher hasher;
    private final TokenService tokens;
    private final MailSender sender;
    private final WorkspaceContext ctx;
    private final String consoleUrl;

    public MemberInviteService(MemberAccessRepository members, MemberAccessService access, UserRepository users,
                               WorkspaceRepository workspaces, PlanLimits planLimits, PasswordHasher hasher,
                               TokenService tokens, MailSender sender, WorkspaceContext ctx,
                               @Value("${app.console-url:http://localhost:5175}") String consoleUrl) {
        this.members = members;
        this.access = access;
        this.users = users;
        this.workspaces = workspaces;
        this.planLimits = planLimits;
        this.hasher = hasher;
        this.tokens = tokens;
        this.sender = sender;
        this.ctx = ctx;
        this.consoleUrl = consoleUrl;
    }

    // ── 초대 (콘솔, ADMIN) ─────────────────────────────────────────────────

    public InviteView invite(InviteMemberRequest request) {
        requireAdmin();
        Long workspaceId = ctx.currentWorkspaceId();
        if (request.email() == null || request.email().isBlank()) {
            throw new IllegalArgumentException("이메일을 입력해주세요.");
        }
        String role = requireRole(request.role());
        String email = User.normalizeEmail(request.email());
        if (!EmailAddressValidator.isSendable(email)) {
            throw new IllegalArgumentException("이메일 주소를 다시 확인해주세요.");
        }
        if (users.existsByEmail(email)) {
            // 한 계정은 한 워크스페이스에만 속한다 — 이미 가입한 주소는 초대할 수 없다
            throw new IllegalStateException("이미 가입된 이메일이에요: " + email);
        }
        Instant now = Instant.now();
        boolean reinvite = members.findPendingInvites(workspaceId, now).stream()
                .anyMatch(i -> i.email().equals(email));
        if (!reinvite) {
            assertSeatAvailable(workspaceId, now, 1);
        }
        if (members.countInvitesSince(workspaceId, now.minus(Duration.ofHours(1))) >= INVITES_PER_HOUR) {
            throw new RateLimitExceededException("초대는 한 시간에 " + INVITES_PER_HOUR + "건까지 보낼 수 있어요. 잠시 뒤 다시 시도해주세요.");
        }

        String token = newToken();
        Instant expiresAt = now.plus(Duration.ofDays(VALID_DAYS));
        members.saveInvite(workspaceId, email, role, token, ctx.currentUserEmail(), now, expiresAt);
        Workspace workspace = workspaces.findById(workspaceId)
                .orElseThrow(() -> new NoSuchElementException("workspace not found"));
        sendInviteMail(workspace, email, token);
        log.info("멤버 초대: workspace={} role={}", workspaceId, role);
        return members.findInviteByToken(token).map(i -> toView(i, workspace.getName()))
                .orElseThrow(() -> new IllegalStateException("초대를 저장하지 못했습니다."));
    }

    public List<InviteView> pendingInvites() {
        requireAdmin();
        Long workspaceId = ctx.currentWorkspaceId();
        String name = workspaces.findById(workspaceId).map(Workspace::getName).orElse("");
        return members.findPendingInvites(workspaceId, Instant.now()).stream()
                .map(i -> toView(i, name)).toList();
    }

    public void revokeInvite(Long inviteId) {
        requireAdmin();
        if (!members.deleteInvite(ctx.currentWorkspaceId(), inviteId)) {
            throw new NoSuchElementException("invite not found: " + inviteId);
        }
    }

    // ── 수락 (공개 — 링크의 토큰이 자격이다) ────────────────────────────────────

    /** 수락 화면에 보여 줄 초대 내용. 없거나 만료·사용된 토큰이면 404. */
    public InviteView preview(String token) {
        Invite invite = usable(token);
        String name = workspaces.findById(invite.workspaceId()).map(Workspace::getName).orElse("");
        return toView(invite, name);
    }

    /**
     * 초대 수락 — 계정을 만들고 바로 로그인된 응답을 돌려준다. 링크가 메일로 갔으므로 그 주소의
     * 소유는 이미 확인된 것으로 본다(가입 이메일 인증을 다시 요구하지 않는다).
     */
    public AuthResponse accept(AcceptInviteRequest request) {
        if (request.password() == null || request.password().length() < 8) {
            throw new IllegalArgumentException("비밀번호는 8자 이상이어야 합니다.");
        }
        Invite invite = usable(request.token());
        if (users.existsByEmail(invite.email())) {
            throw new IllegalStateException("이미 가입된 이메일이에요. 로그인해주세요.");
        }
        Instant now = Instant.now();
        // 수락 claim — 같은 링크로 동시에 두 번 눌러도 계정은 하나만 만들어진다
        if (!members.markInviteAccepted(request.token(), now)) {
            throw new NoSuchElementException("초대 링크가 만료됐거나 이미 사용됐어요.");
        }
        User user = User.register(invite.email(), hasher.hash(request.password()),
                request.displayName() == null || request.displayName().isBlank()
                        ? invite.email().split("@")[0] : request.displayName().trim());
        user.setWorkspaceId(invite.workspaceId());
        user.setRole(invite.role());
        user.setEmailVerifiedAt(now);
        User saved = users.save(user);
        String workspaceName = workspaces.findById(invite.workspaceId()).map(Workspace::getName).orElse(null);
        log.info("초대 수락: workspace={} role={}", invite.workspaceId(), invite.role());
        return new AuthResponse(tokens.issue(saved, io.github.ahrimjang.mail.core.domain.LoginMethod.PASSWORD), saved.getEmail(), saved.getDisplayName(),
                workspaceName, saved.getRole(), true);
    }

    private Invite usable(String token) {
        if (token == null || token.isBlank() || token.length() > 64) {
            throw new NoSuchElementException("초대 링크가 올바르지 않아요.");
        }
        return members.findInviteByToken(token)
                .filter(i -> i.usable(Instant.now()))
                .orElseThrow(() -> new NoSuchElementException("초대 링크가 만료됐거나 이미 사용됐어요. 관리자에게 다시 초대를 요청해주세요."));
    }

    // ── 비활성화 (콘솔, ADMIN) ──────────────────────────────────────────────

    public void deactivate(Long userId) {
        requireAdmin();
        Long workspaceId = ctx.currentWorkspaceId();
        User target = requireMember(userId);
        if (target.getEmail().equalsIgnoreCase(ctx.currentUserEmail())) {
            throw new IllegalStateException("자기 자신은 비활성화할 수 없어요.");
        }
        Set<Long> inactive = members.deactivatedUserIds(workspaceId);
        if ("ADMIN".equals(target.getRole()) && !inactive.contains(userId)) {
            long activeAdmins = users.findByWorkspaceId(workspaceId).stream()
                    .filter(u -> "ADMIN".equals(u.getRole()) && !inactive.contains(u.getId()))
                    .count();
            if (activeAdmins <= 1) {
                throw new IllegalStateException("마지막 관리자는 비활성화할 수 없어요.");
            }
        }
        members.deactivate(userId, workspaceId, User.normalizeEmail(target.getEmail()),
                ctx.currentUserEmail(), Instant.now());
        access.reload();   // 그 계정의 다음 요청부터 401
        log.info("멤버 비활성화: workspace={} user={}", workspaceId, userId);
    }

    public void reactivate(Long userId) {
        requireAdmin();
        Long workspaceId = ctx.currentWorkspaceId();
        requireMember(userId);
        if (members.deactivatedUserIds(workspaceId).contains(userId)) {
            assertSeatAvailable(workspaceId, Instant.now(), 1);   // 자리가 있어야 되돌린다
            members.reactivate(userId, workspaceId);
            access.reload();
            log.info("멤버 재활성화: workspace={} user={}", workspaceId, userId);
        }
    }

    /** 이 워크스페이스의 비활성 멤버 id — 멤버 목록이 표시에 쓴다. */
    public Set<Long> deactivatedIds() {
        return members.deactivatedUserIds(ctx.currentWorkspaceId());
    }

    // ── 공통 ─────────────────────────────────────────────────────────────

    /** 활성 멤버 + 대기 중인 초대 + 이번에 늘릴 수가 플랜의 멤버 한도 이내인가. */
    private void assertSeatAvailable(Long workspaceId, Instant now, int adding) {
        Plan plan = planLimits.planOf(workspaceId);
        Integer limit = plan == null ? null : plan.memberLimit();
        if (limit == null) {
            return;
        }
        long active = users.countByWorkspaceId(workspaceId) - members.deactivatedUserIds(workspaceId).size();
        long pending = members.countPendingInvites(workspaceId, now);
        if (active + pending + adding > limit) {
            throw new PlanLimitExceededException(String.format(
                    "%s 플랜의 멤버 한도(%d명)에 도달했어요 — 활성 멤버 %d명, 대기 중인 초대 %d건. "
                            + "초대를 취소하거나 멤버를 비활성화하거나, 플랜을 올려주세요.",
                    plan.name(), limit, active, pending));
        }
    }

    private User requireMember(Long userId) {
        return users.findById(userId)
                .filter(u -> u.getWorkspaceId().equals(ctx.currentWorkspaceId()))
                .orElseThrow(() -> new NoSuchElementException("user not found: " + userId));
    }

    private void sendInviteMail(Workspace workspace, String email, String token) {
        String link = consoleUrl + "/accept-invite?token=" + token;
        String name = escape(workspace.getName());
        String body = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px">
                  <h2 style="margin:0 0 12px">%s 워크스페이스에 초대됐어요</h2>
                  <p style="color:#555;line-height:1.7">Outpace 의 <b>%s</b> 워크스페이스에서 함께 일하도록 초대받았습니다.
                     아래 버튼에서 비밀번호를 정하면 바로 시작할 수 있어요.</p>
                  <p style="margin:24px 0">
                    <a href="%s" style="background:#4f46e5;color:#fff;padding:12px 20px;
                       border-radius:8px;text-decoration:none;font-weight:700">초대 수락하기</a>
                  </p>
                  <p style="color:#999;font-size:12px;line-height:1.6">이 링크는 %d일 동안, 한 번만 쓸 수 있어요.
                     초대받을 일이 없다면 이 메일은 무시하세요.<br>버튼이 안 눌리면 링크를 복사하세요: %s</p>
                </div>
                """.formatted(name, name, link, VALID_DAYS, link);
        try {
            sender.send(email, "[Outpace] " + workspace.getName() + " 워크스페이스 초대", body, null, "Outpace", null);
        } catch (Exception e) {
            // 초대는 저장됐다 — 다시 초대하면 새 링크가 간다
            log.error("초대 메일 발송 실패: workspace={}", workspace.getId(), e);
        }
    }

    private static InviteView toView(Invite i, String workspaceName) {
        return new InviteView(i.id(), i.email(), i.role(), workspaceName, i.invitedBy(), i.createdAt(), i.expiresAt());
    }

    private static String requireRole(String role) {
        if (!"ADMIN".equals(role) && !"OPERATOR".equals(role)) {
            throw new IllegalArgumentException("role must be ADMIN or OPERATOR");
        }
        return role;
    }

    private void requireAdmin() {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("workspace admin role required");
        }
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
