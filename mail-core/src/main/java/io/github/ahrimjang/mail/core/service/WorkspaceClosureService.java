package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.WorkspaceClosureView;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceClosureRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceClosureRepository.Closure;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * 워크스페이스 탈퇴(삭제) 신청 — 신청, 유예, 취소.
 *
 * <p>관리자가 신청하면 유예 기간({@code app.closure.grace-days}) 동안 데이터는 그대로 두고 새 발송만 막는다.
 * 그 안에는 관리자가 취소할 수 있다. 유예가 끝나면 삭제 대상이 되고, 그 워크스페이스의 계정은 새로 로그인할 수 없다.
 *
 * <p><b>실제 삭제(파기)는 여기서 하지 않는다.</b> {@link #reportDue()} 는 삭제 대상과 그 규모를 로그로 보고할 뿐이다.
 * 무엇을 지우고 무엇을 법정 기간 동안 남길지(결제 기록 등)가 정해진 뒤에 파기 작업을 붙인다.
 */
@Service
public class WorkspaceClosureService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceClosureService.class);
    private static final int REPORT_LIMIT = 100;

    private final WorkspaceClosureRepository closures;
    private final WorkspaceRepository workspaces;
    private final UserRepository users;
    private final WorkspaceContext ctx;
    private final int graceDays;
    private final String purgeMode;

    public WorkspaceClosureService(WorkspaceClosureRepository closures, WorkspaceRepository workspaces,
                                   UserRepository users, WorkspaceContext ctx,
                                   @Value("${app.closure.grace-days:7}") int graceDays,
                                   @Value("${app.closure.purge-mode:dry-run}") String purgeMode) {
        this.closures = closures;
        this.workspaces = workspaces;
        this.users = users;
        this.ctx = ctx;
        this.graceDays = Math.max(1, graceDays);
        this.purgeMode = purgeMode == null ? "dry-run" : purgeMode.trim().toLowerCase();
    }

    // ── 콘솔 ──────────────────────────────────────────────────────────────

    /** 내 워크스페이스의 탈퇴 신청 상태 — 멤버 누구나 본다(콘솔 상단 안내). */
    public WorkspaceClosureView status() {
        Long ws = ctx.currentWorkspaceId();
        boolean paid = workspaces.findById(ws)
                .map(w -> w.getPlan() != Plan.STARTER).orElse(false);
        return closures.find(ws)
                .map(c -> new WorkspaceClosureView(true, c.requestedAt(), c.purgeAfter(), c.requestedBy(),
                        graceDays, paid))
                .orElseGet(() -> new WorkspaceClosureView(false, null, null, null, graceDays, paid));
    }

    /** 탈퇴 신청 (ADMIN) — 워크스페이스 이름을 그대로 입력해야 한다. 이미 신청돼 있으면 기한은 그대로다. */
    public WorkspaceClosureView request(String confirmName) {
        requireAdmin();
        Long ws = ctx.currentWorkspaceId();
        Workspace workspace = workspaces.findById(ws)
                .orElseThrow(() -> new NoSuchElementException("워크스페이스를 찾을 수 없습니다."));
        if (confirmName == null || !workspace.getName().trim().equals(confirmName.trim())) {
            throw new IllegalArgumentException("워크스페이스 이름이 일치하지 않아요. 이름을 그대로 입력해 주세요.");
        }
        Instant now = Instant.now();
        if (closures.request(ws, ctx.currentUserEmail(), now, now.plus(Duration.ofDays(graceDays)))) {
            log.info("워크스페이스 탈퇴 신청: workspace={} by={}", ws, ctx.currentUserEmail());
        }
        return status();
    }

    /** 탈퇴 신청 취소 (ADMIN) — 유예가 남아 있을 때만. */
    public WorkspaceClosureView cancel() {
        requireAdmin();
        Long ws = ctx.currentWorkspaceId();
        if (closures.cancelIfWithinGrace(ws, Instant.now())) {
            log.info("워크스페이스 탈퇴 신청 취소: workspace={} by={}", ws, ctx.currentUserEmail());
        } else if (closures.find(ws).isPresent()) {
            throw new IllegalStateException("유예 기간이 지나 취소할 수 없어요. 고객 지원으로 문의해 주세요.");
        }
        return status();
    }

    // ── 게이트 ────────────────────────────────────────────────────────────

    /** 탈퇴 신청 중에는 새 발송을 받지 않는다(캠페인 등록·트랜잭셔널 발송의 게이트). */
    public void assertNotClosing(Long workspaceId) {
        if (closures.find(workspaceId).isPresent()) {
            throw new IllegalStateException(
                    "워크스페이스 삭제를 신청한 상태라 새 발송을 등록할 수 없어요. 계속 쓰려면 관리 페이지에서 삭제 신청을 취소해 주세요.");
        }
    }

    /** 유예가 끝난 워크스페이스의 계정은 새로 로그인할 수 없다. 로그인 성공 직후에 부른다. */
    public void assertLoginAllowed(String email) {
        if (email == null) {
            return;
        }
        Instant now = Instant.now();
        boolean closed = users.findByEmail(User.normalizeEmail(email))
                .flatMap(u -> closures.find(u.getWorkspaceId()))
                .map(c -> c.graceOver(now))
                .orElse(false);
        if (closed) {
            throw new IllegalStateException("삭제 처리 중인 워크스페이스의 계정이에요. 문의는 support@outpacemail.com 으로 보내 주세요.");
        }
    }

    // ── 워커: 삭제 대상 보고 ───────────────────────────────────────────────

    public String purgeMode() {
        return purgeMode;
    }

    /**
     * 유예가 끝난 삭제 대상을 로그로 보고한다. <b>어떤 모드에서도 데이터를 지우지 않는다</b> —
     * {@code delete} 로 설정돼 있어도 파기 작업이 아직 없다는 경고만 남긴다.
     *
     * @return 보고한 삭제 대상 수
     */
    public int reportDue() {
        if ("off".equals(purgeMode)) {
            return 0;
        }
        List<Closure> due = closures.findDue(Instant.now(), REPORT_LIMIT);
        for (Closure c : due) {
            var f = closures.footprint(c.workspaceId());
            log.info("탈퇴 삭제 대상(모의 실행 — 지우지 않음): workspace={} '{}' plan={} 신청={} 유예종료={} "
                            + "/ 계정 {} · 연락처 {} · 캠페인 {} · 메시지 {} · 결제기록 {} · 자동결제 {}",
                    c.workspaceId(), f.workspaceName(), f.plan(), c.requestedAt(), c.purgeAfter(),
                    f.users(), f.contacts(), f.campaigns(), f.messages(), f.payments(),
                    f.activeSubscription() ? "있음" : "없음");
        }
        if (!due.isEmpty() && "delete".equals(purgeMode)) {
            log.warn("APP_CLOSURE_PURGE_MODE=delete 이지만 파기 작업은 아직 구현되지 않았다 — 삭제 대상 {}건을 지우지 않았다. "
                    + "보존 범위가 정해질 때까지 운영자가 직접 처리한다.", due.size());
        }
        return due.size();
    }

    private void requireAdmin() {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("workspace admin role required");
        }
    }
}
