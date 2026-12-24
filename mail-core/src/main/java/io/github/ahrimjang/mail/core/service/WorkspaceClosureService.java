package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.WorkspaceClosureView;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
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
 * <p>관리자가 신청하면 유예 기간({@code app.closure.grace-days}) 동안 데이터는 그대로 두고 새 발송과
 * 구독 API 수신을 막는다. 유예는 실수를 되돌리는 창구이지 사용 기간이 아니다 — 그 안에는 로그인과 취소만 된다.
 * 유예가 끝나면 삭제 대상이 되고, 그 워크스페이스의 계정은 새로 로그인할 수 없다.
 *
 * <p>신청할 때 함께 일어나는 일: 발송 중인 캠페인이 있으면 신청을 받지 않는다(발송 중 컷오프 금지),
 * 예약 캠페인은 취소한다, 정기 결제는 다음 결제일에 해지되도록 예약한다(추가 청구 없음, 남은 기간 환불 없음 —
 * 현행 환불 규정 그대로), 관리자 전원에게 메일로 알린다(다른 관리자가 유예 안에 되돌릴 수 있게).
 *
 * <p><b>파기는 기본으로 꺼져 있다.</b> {@link #reportDue()} 는 {@code app.closure.purge-mode} 가
 * {@code dry-run}(기본)이면 삭제 대상과 규모를 로그로 보고만 하고, {@code delete} 일 때만 실제로 지운다
 * (지우는 범위와 남기는 범위는 {@link WorkspaceClosureRepository#purge}). 되돌릴 수 없으므로 켜는 것은 운영자의 결정이다.
 */
@Service
public class WorkspaceClosureService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceClosureService.class);
    private static final int REPORT_LIMIT = 100;

    private final WorkspaceClosureRepository closures;
    private final WorkspaceRepository workspaces;
    private final UserRepository users;
    private final CampaignRepository campaigns;
    private final MailMessageRepository messages;
    private final SubscriptionRepository subscriptions;
    private final MailSender sender;
    private final WorkspaceContext ctx;
    private final int graceDays;
    private final String purgeMode;
    private final String consoleUrl;
    /** 삭제 신청을 받는가 — 꺼져 있으면(기본) 새 신청을 받지 않는다. 이미 들어온 신청의 조회·취소는 된다. */
    private final boolean enabled;

    @org.springframework.beans.factory.annotation.Autowired
    public WorkspaceClosureService(WorkspaceClosureRepository closures, WorkspaceRepository workspaces,
                                   UserRepository users, CampaignRepository campaigns,
                                   MailMessageRepository messages, SubscriptionRepository subscriptions,
                                   MailSender sender, WorkspaceContext ctx,
                                   @Value("${app.closure.grace-days:7}") int graceDays,
                                   @Value("${app.closure.purge-mode:dry-run}") String purgeMode,
                                   @Value("${app.console-url:http://localhost:5175}") String consoleUrl,
                                   @Value("${app.account-deletion.enabled:false}") boolean enabled) {
        this(closures, workspaces, users, campaigns, messages, subscriptions, sender, ctx, graceDays, purgeMode,
                consoleUrl, enabled, null);
    }

    /** 테스트용 — 기능이 켜진 상태. */
    public WorkspaceClosureService(WorkspaceClosureRepository closures, WorkspaceRepository workspaces,
                                   UserRepository users, CampaignRepository campaigns,
                                   MailMessageRepository messages, SubscriptionRepository subscriptions,
                                   MailSender sender, WorkspaceContext ctx,
                                   @Value("${app.closure.grace-days:7}") int graceDays,
                                   @Value("${app.closure.purge-mode:dry-run}") String purgeMode,
                                   @Value("${app.console-url:http://localhost:5175}") String consoleUrl) {
        this(closures, workspaces, users, campaigns, messages, subscriptions, sender, ctx, graceDays, purgeMode,
                consoleUrl, true, null);
    }

    private WorkspaceClosureService(WorkspaceClosureRepository closures, WorkspaceRepository workspaces,
                                    UserRepository users, CampaignRepository campaigns,
                                    MailMessageRepository messages, SubscriptionRepository subscriptions,
                                    MailSender sender, WorkspaceContext ctx, int graceDays, String purgeMode,
                                    String consoleUrl, boolean enabled, Void marker) {
        this.enabled = enabled;
        this.closures = closures;
        this.workspaces = workspaces;
        this.users = users;
        this.campaigns = campaigns;
        this.messages = messages;
        this.subscriptions = subscriptions;
        this.sender = sender;
        this.consoleUrl = consoleUrl;
        this.ctx = ctx;
        this.graceDays = Math.max(1, graceDays);
        this.purgeMode = purgeMode == null ? "dry-run" : purgeMode.trim().toLowerCase();
    }

    // ── 콘솔 ──────────────────────────────────────────────────────────────

    /** 내 워크스페이스의 탈퇴 신청 상태 — 멤버 누구나 본다(콘솔 상단 안내). */
    public WorkspaceClosureView status() {
        Long ws = ctx.currentWorkspaceId();
        // 정기 결제 중인가 — 운영자가 부여한 유료 플랜은 청구가 없으므로 해당하지 않는다
        boolean paid = subscriptions.find(ws).isPresent();
        return closures.find(ws)
                .map(c -> new WorkspaceClosureView(enabled, true, c.requestedAt(), c.purgeAfter(), c.requestedBy(),
                        graceDays, paid))
                .orElseGet(() -> new WorkspaceClosureView(enabled, false, null, null, null, graceDays, paid));
    }

    public WorkspaceClosureView request(String confirmName) {
        return request(confirmName, null);
    }

    /** 탈퇴 신청 (ADMIN) — 워크스페이스 이름을 그대로 입력해야 한다. 이미 신청돼 있으면 기한은 그대로다. */
    public WorkspaceClosureView request(String confirmName, Boolean acknowledgeNoRefund) {
        requireAdmin();
        if (!enabled) {
            throw new IllegalStateException("워크스페이스 삭제 신청은 아직 열려 있지 않아요. support@outpacemail.com 으로 문의해 주세요.");
        }
        Long ws = ctx.currentWorkspaceId();
        Workspace workspace = workspaces.findById(ws)
                .orElseThrow(() -> new NoSuchElementException("워크스페이스를 찾을 수 없습니다."));
        if (confirmName == null || !workspace.getName().trim().equals(confirmName.trim())) {
            throw new IllegalArgumentException("워크스페이스 이름이 일치하지 않아요. 이름을 그대로 입력해 주세요.");
        }
        if (closures.find(ws).isPresent()) {
            return status();   // 이미 신청됨 — 기한도, 아래의 부수 처리도 다시 하지 않는다
        }
        boolean subscribed = subscriptions.find(ws).isPresent();
        if (subscribed && !Boolean.TRUE.equals(acknowledgeNoRefund)) {
            throw new IllegalArgumentException("정기 결제 중이에요. 남은 이용 기간은 환불되지 않는다는 안내를 확인해 주세요.");
        }
        if (closures.countActiveCampaigns(ws) > 0) {
            throw new IllegalStateException("발송 중인 캠페인이 있어요. 발송이 끝난 뒤 다시 신청해 주세요.");
        }
        Instant now = Instant.now();
        Instant purgeAfter = now.plus(Duration.ofDays(graceDays));
        if (!closures.request(ws, ctx.currentUserEmail(), now, purgeAfter)) {
            return status();   // 다른 관리자가 방금 신청했다
        }
        // 여기부터는 신청 claim 을 이긴 쪽만 — 부수 처리는 한 번씩만 일어난다
        int canceled = 0;
        for (Long id : closures.findScheduledCampaignIds(ws)) {
            if (campaigns.claimForCancel(id)) {
                messages.cancelPendingByCampaign(id);
                canceled++;
            }
        }
        if (subscribed) {
            // 다음 결제일에 해지 — 추가 청구가 없다. 남은 기간은 환불하지 않는다(현행 환불 규정)
            subscriptions.setPendingPlan(ws, Plan.STARTER);
        }
        log.info("워크스페이스 탈퇴 신청: workspace={} by={} 예약 취소={}건 구독 해지 예약={}",
                ws, ctx.currentUserEmail(), canceled, subscribed);
        notifyAdmins(ws, workspace, purgeAfter, canceled, subscribed);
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

    private static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");

    /** 신청 사실을 관리자 전원에게 알린다 — 실패해도 신청은 유효하다(콘솔 상단에도 뜬다). */
    private void notifyAdmins(Long workspaceId, Workspace workspace, Instant purgeAfter, int canceledCampaigns, boolean subscribed) {
        java.time.LocalDate until = purgeAfter.atZone(KST).toLocalDate();
        String untilText = until.getYear() + "년 " + until.getMonthValue() + "월 " + until.getDayOfMonth() + "일";
        String name = escape(workspace.getName());
        String body = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px">
                  <h2 style="margin:0 0 12px">워크스페이스 삭제가 신청됐어요</h2>
                  <p style="color:#555;line-height:1.7"><b>%s</b> 워크스페이스의 삭제를 %s 님이 신청했습니다.
                     <b>%s</b>까지는 관리 페이지에서 취소할 수 있고, 그 뒤에는 로그인할 수 없으며 데이터가 삭제됩니다.</p>
                  <p style="color:#555;line-height:1.7">신청 중에는 새 캠페인을 등록할 수 없습니다.%s%s</p>
                  <p style="margin:24px 0">
                    <a href="%s/settings" style="background:#4f46e5;color:#fff;padding:12px 20px;
                       border-radius:8px;text-decoration:none;font-weight:700">관리 페이지 열기</a>
                  </p>
                  <p style="color:#999;font-size:12px;line-height:1.6">수신 동의·수신거부 기록이 필요하면 삭제 전에
                     관리 페이지와 수신자 화면에서 내려받아 두세요. 신청한 적이 없다면 바로 취소해 주세요.</p>
                </div>
                """.formatted(name, escape(ctx.currentUserEmail()), untilText,
                canceledCampaigns > 0 ? " 예약해 둔 캠페인 " + canceledCampaigns + "건은 취소했습니다." : "",
                subscribed ? " 정기 결제는 다음 결제일에 해지되며 추가 청구는 없습니다." : "",
                consoleUrl);
        for (String email : closures.findAdminEmails(workspaceId)) {
            try {
                sender.send(email, "[Outpace] " + workspace.getName() + " 워크스페이스 삭제 신청", body, null, "Outpace", null);
            } catch (Exception e) {
                log.error("탈퇴 신청 알림 메일 발송 실패: workspace={}", workspaceId, e);
            }
        }
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ── 게이트 ────────────────────────────────────────────────────────────

    /** 탈퇴 신청 중에는 새 발송을 받지 않는다(캠페인 등록·트랜잭셔널 발송의 게이트). */
    public void assertNotClosing(Long workspaceId) {
        if (closures.find(workspaceId).isPresent()) {
            throw new IllegalStateException(
                    "워크스페이스 삭제를 신청한 상태라 새 발송을 등록할 수 없어요. 계속 쓰려면 관리 페이지에서 삭제 신청을 취소해 주세요.");
        }
    }

    /** 탈퇴 신청 중인가 — 구독 API 처럼 로그인 맥락이 없는 경로가 쓴다. */
    public boolean isClosing(Long workspaceId) {
        return closures.find(workspaceId).isPresent();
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
     * 유예가 끝난 삭제 대상을 처리한다. {@code dry-run} 이면 대상과 규모를 로그로 보고만 하고,
     * {@code delete} 이면 보고한 뒤 실제로 파기한다(되돌릴 수 없다). {@code off} 면 아무것도 하지 않는다.
     *
     * @return 보고(또는 파기)한 삭제 대상 수
     */
    public int reportDue() {
        if ("off".equals(purgeMode)) {
            return 0;
        }
        List<Closure> due = closures.findDue(Instant.now(), REPORT_LIMIT);
        for (Closure c : due) {
            var f = closures.footprint(c.workspaceId());
            log.info("탈퇴 삭제 대상({}): workspace={} '{}' plan={} 신청={} 유예종료={} "
                            + "/ 계정 {} · 연락처 {} · 캠페인 {} · 메시지 {} · 결제기록 {} · 자동결제 {}",
                    "delete".equals(purgeMode) ? "파기 실행" : "모의 실행 — 지우지 않음",
                    c.workspaceId(), f.workspaceName(), f.plan(), c.requestedAt(), c.purgeAfter(),
                    f.users(), f.contacts(), f.campaigns(), f.messages(), f.payments(),
                    f.activeSubscription() ? "있음" : "없음");
            if ("delete".equals(purgeMode)) {
                try {
                    var result = closures.purge(c.workspaceId(), Instant.now());
                    if (result.purged()) {
                        log.warn("워크스페이스 파기 완료: workspace={} 지운 행 {} · 디스크에 남은 업로드 파일 {}개(운영자가 직접 삭제): {}",
                                c.workspaceId(), result.rows(), result.uploadFiles().size(), result.uploadFiles());
                    }
                } catch (RuntimeException e) {
                    // 구문마다 다시 돌려도 안전하다 — 다음 실행이 이어서 끝낸다
                    log.error("워크스페이스 파기 실패(다음 실행에서 이어서 시도): workspace={}", c.workspaceId(), e);
                }
            }
        }
        return due.size();
    }

    private void requireAdmin() {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("workspace admin role required");
        }
    }
}
