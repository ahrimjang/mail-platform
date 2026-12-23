package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.CreateWorkspaceUserRequest;
import io.github.ahrimjang.mail.common.UpdateUserRoleRequest;
import io.github.ahrimjang.mail.common.UpdateWorkspaceRequest;
import io.github.ahrimjang.mail.common.WorkspaceUserView;
import io.github.ahrimjang.mail.common.WorkspaceView;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.PasswordHasher;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * Admin console of a tenant workspace: settings (rename + BYO connector
 * selection) and member management (ADMIN runs the workspace, OPERATOR runs
 * campaigns). Every mutation requires the ADMIN role; reads are open to any
 * member so the console can show where it is operating.
 */
@Service
public class WorkspaceService {

    private final WorkspaceRepository workspaces;
    private final UserRepository users;
    private final PasswordHasher hasher;
    private final WorkspaceContext ctx;
    private final PlanLimits planLimits;
    private final SubscriptionRepository subscriptions;
    private final io.github.ahrimjang.mail.core.port.MemberAccessRepository memberAccess;

    public WorkspaceService(WorkspaceRepository workspaces, UserRepository users,
                            PasswordHasher hasher, WorkspaceContext ctx, PlanLimits planLimits,
                            SubscriptionRepository subscriptions,
                            io.github.ahrimjang.mail.core.port.MemberAccessRepository memberAccess) {
        this.subscriptions = subscriptions;
        this.memberAccess = memberAccess;
        this.workspaces = workspaces;
        this.users = users;
        this.hasher = hasher;
        this.ctx = ctx;
        this.planLimits = planLimits;
    }

    /** The acting user's workspace. */
    public WorkspaceView current() {
        return toView(requireWorkspace());
    }

    /** Rename and/or adjust send pacing (ADMIN only). */
    public WorkspaceView update(UpdateWorkspaceRequest request) {
        requireAdmin();
        Workspace workspace = requireWorkspace();
        if (request.name() == null || request.name().isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        if (request.sendRatePerSec() != null && request.sendRatePerSec() < 1) {
            throw new IllegalArgumentException("send rate must be at least 1 msg/sec");
        }
        // 플랜 상한 검사 — 상한이 있는 플랜은 미설정(무제한)도 거부된다
        planLimits.assertSendRateWithinCap(ctx.currentWorkspaceId(), request.sendRatePerSec());
        workspace.setName(request.name().trim());
        workspace.setSendRatePerSec(request.sendRatePerSec());
        return toView(workspaces.save(workspace));
    }

    /** Members of the acting user's workspace (ADMIN only). */
    public List<WorkspaceUserView> members() {
        requireAdmin();
        java.util.Set<Long> inactive = memberAccess.deactivatedUserIds(ctx.currentWorkspaceId());
        return users.findByWorkspaceId(ctx.currentWorkspaceId()).stream()
                .map(u -> toUserView(u, inactive.contains(u.getId())))
                .toList();
    }

    /** Create a member account inside this workspace (ADMIN only). */
    public WorkspaceUserView addMember(CreateWorkspaceUserRequest request) {
        requireAdmin();
        if (request.email() == null || request.email().isBlank()
                || request.password() == null || request.password().isBlank()) {
            throw new IllegalArgumentException("email and password are required");
        }
        String role = requireRole(request.role());
        String email = User.normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new IllegalStateException("email already registered: " + email);
        }
        planLimits.assertMemberAddable(ctx.currentWorkspaceId());
        User user = User.register(email, hasher.hash(request.password()), request.displayName());
        user.setWorkspaceId(ctx.currentWorkspaceId());
        user.setRole(role);
        return toUserView(users.save(user));
    }

    /**
     * Change a member's role (ADMIN only). The last ADMIN cannot be demoted —
     * a workspace must always have someone who can run it.
     */
    public WorkspaceUserView changeRole(Long userId, UpdateUserRoleRequest request) {
        requireAdmin();
        String role = requireRole(request.role());
        User user = users.findById(userId)
                .filter(u -> u.getWorkspaceId().equals(ctx.currentWorkspaceId()))
                .orElseThrow(() -> new NoSuchElementException("user not found: " + userId));
        if ("OPERATOR".equals(role) && "ADMIN".equals(user.getRole()) && countAdmins() <= 1) {
            throw new IllegalStateException("cannot demote the last admin");
        }
        user.setRole(role);
        return toUserView(users.save(user));
    }

    private long countAdmins() {
        return users.findByWorkspaceId(ctx.currentWorkspaceId()).stream()
                .filter(u -> "ADMIN".equals(u.getRole()))
                .count();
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

    private Workspace requireWorkspace() {
        return workspaces.findById(ctx.currentWorkspaceId())
                .orElseThrow(() -> new NoSuchElementException("workspace not found"));
    }

    private WorkspaceView toView(Workspace w) {
        var subscription = subscriptions.find(w.getId()).orElse(null);
        // 사용량(monthlySent)은 청구·한도 공용 수치라 PlanLimits 가 단일 출처다
        io.github.ahrimjang.mail.core.domain.Plan plan = w.getPlan();
        return new WorkspaceView(w.getId(), w.getName(), plan.name(),
                plan.monthlySendLimit(), plan.contactLimit(), plan.memberLimit(), plan.sendRateCap(),
                w.getSendRatePerSec(), w.getBillingKey() != null, w.getCreatedAt(),
                users.countByWorkspaceId(w.getId()), planLimits.monthlySent(w.getId()),
                // 자동 갱신 대상일 때만 값이 있다(무료·운영자 부여 플랜은 null)
                subscription == null ? null : subscription.periodDue().toString(),
                subscription == null || subscription.pendingPlan() == null
                        ? null : subscription.pendingPlan().name());
    }

    private static WorkspaceUserView toUserView(User u) {
        return toUserView(u, false);
    }

    private static WorkspaceUserView toUserView(User u, boolean deactivated) {
        return new WorkspaceUserView(u.getId(), u.getEmail(), u.getDisplayName(), u.getRole(), u.getCreatedAt(),
                deactivated);
    }
}
