package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.CampaignStatus;
import io.github.ahrimjang.mail.common.MessageStatus;
import io.github.ahrimjang.mail.common.OpsAuditEntry;
import io.github.ahrimjang.mail.common.OpsCampaignRow;
import io.github.ahrimjang.mail.common.OpsSignalsView;
import io.github.ahrimjang.mail.common.OpsWorkspaceDetail;
import io.github.ahrimjang.mail.common.OpsWorkspaceRow;
import io.github.ahrimjang.mail.common.WorkspaceUserView;
import io.github.ahrimjang.mail.core.domain.Campaign;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.LoginMethod;
import io.github.ahrimjang.mail.core.domain.PlatformAuditEntry;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository.WorkspaceStatusCount;
import io.github.ahrimjang.mail.core.port.PlatformAuditRepository;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

/**
 * 플랫폼 운영자 콘솔(/ops) — 테넌트를 넘나드는 조회와 조치. 매뉴얼 5·6절이 psql 로 하던
 * 정지/해제·플랜 조정·캠페인 중단을 화면으로 옮긴 것이다.
 *
 * <p>이 서비스는 **테넌트 격리 원칙의 의도적 예외**다. 그래서 세 가지를 지킨다:
 * 모든 진입점이 {@link WorkspaceContext#isPlatformOperator()} 를 먼저 본다(403),
 * 워크스페이스는 ctx 가 아니라 명시 인자로 받는다, 변경은 전부 감사 로그에 남긴다.
 * 조치 자체는 기존 도메인 규칙을 그대로 쓴다 — 정지 컬럼, 플랜 적용의 속도 상한 클램프,
 * 캠페인 abort 의 조건부 UPDATE 는 콘솔 경로와 같은 코드다.
 */
@Service
public class PlatformOpsService {

    private static final Logger log = LoggerFactory.getLogger(PlatformOpsService.class);
    static final Duration BOUNCE_WINDOW = Duration.ofDays(30);
    static final int RECENT_CAMPAIGNS = 20;
    static final int MAX_SEARCH = 100;
    static final int MAX_AUDIT = 200;

    /** 프론트가 이 문구를 그대로 보여 준다 — 무엇을 하면 열리는지까지 적는다. */
    static final String GOOGLE_LOGIN_REQUIRED =
            "운영 콘솔은 구글 로그인으로 들어온 세션에서만 열 수 있어요. 로그아웃한 뒤 구글 로그인으로 다시 들어와 주세요.";

    private final WorkspaceContext ctx;
    private boolean requireGoogleLogin;
    private final WorkspaceRepository workspaces;
    private final UserRepository users;
    private final CampaignRepository campaigns;
    private final MailMessageRepository messages;
    private final PlatformAuditRepository audit;
    private final NotificationService notifications;
    private final SubscriptionRepository subscriptions;
    private final io.github.ahrimjang.mail.core.port.WaitlistRepository waitlistEntries;
    private final io.github.ahrimjang.mail.core.port.PlatformFunnelRepository funnel;

    public PlatformOpsService(WorkspaceContext ctx, WorkspaceRepository workspaces, UserRepository users,
                              CampaignRepository campaigns, MailMessageRepository messages,
                              PlatformAuditRepository audit, NotificationService notifications,
                              SubscriptionRepository subscriptions,
                              io.github.ahrimjang.mail.core.port.WaitlistRepository waitlistEntries,
                              io.github.ahrimjang.mail.core.port.PlatformFunnelRepository funnel) {
        this.subscriptions = subscriptions;
        this.waitlistEntries = waitlistEntries;
        this.funnel = funnel;
        this.ctx = ctx;
        this.workspaces = workspaces;
        this.users = users;
        this.campaigns = campaigns;
        this.messages = messages;
        this.audit = audit;
        this.notifications = notifications;
    }

    /**
     * 운영 콘솔을 구글 로그인 세션으로만 열 것인가({@code APP_OPS_REQUIRE_GOOGLE_LOGIN}).
     * 기본은 꺼짐 — 운영자 계정이 구글 로그인으로 들어올 수 있는지 확인한 뒤에 켠다.
     */
    @org.springframework.beans.factory.annotation.Value("${app.platform.ops-require-google-login:false}")
    public void setRequireGoogleLogin(boolean requireGoogleLogin) {
        this.requireGoogleLogin = requireGoogleLogin;
    }

    // ── 조회 ─────────────────────────────────────────────────────────────

    /** 전체 워크스페이스 — 기본 정렬은 30일 바운스율 내림차순(문의가 날 곳이 위로). */
    public List<OpsWorkspaceRow> workspaces() {
        requireOperator();
        Stats stats = loadStats();
        return workspaces.findAll().stream()
                .map(w -> rowOf(w, stats))
                .sorted(Comparator.comparingDouble(OpsWorkspaceRow::bounceRate30d).reversed()
                        .thenComparing(OpsWorkspaceRow::createdAt, Comparator.reverseOrder()))
                .toList();
    }

    public OpsWorkspaceDetail workspace(Long id) {
        requireOperator();
        Workspace w = requireWorkspace(id);
        Stats stats = loadStats();
        List<WorkspaceUserView> members = users.findByWorkspaceId(id).stream()
                .map(u -> new WorkspaceUserView(u.getId(), u.getEmail(), u.getDisplayName(), u.getRole(), u.getCreatedAt()))
                .toList();
        Map<Long, String> names = Map.of(id, w.getName());
        List<OpsCampaignRow> recent = campaigns.search(null, id, null, RECENT_CAMPAIGNS).stream()
                .map(c -> campaignRow(c, names))
                .toList();
        return new OpsWorkspaceDetail(rowOf(w, stats), w.getSendRatePerSec(), w.getPlan().sendRateCap(),
                members, recent);
    }

    /** 전 테넌트 캠페인 검색 — 상태·워크스페이스·검색어 전부 선택. */
    public List<OpsCampaignRow> searchCampaigns(CampaignStatus status, Long workspaceId, String q, int limit) {
        requireOperator();
        int capped = Math.max(1, Math.min(MAX_SEARCH, limit));
        String needle = q == null || q.isBlank() ? null : q.trim();
        Map<Long, String> names = workspaceNames();
        return campaigns.search(status, workspaceId, needle, capped).stream()
                .map(c -> campaignRow(c, names))
                .toList();
    }

    /** 운영 신호 — 정지·진행 중·최근 24시간 실패/바운스/중단. */
    public OpsSignalsView signals() {
        requireOperator();
        Instant now = Instant.now();
        Instant dayAgo = now.minus(Duration.ofHours(24));
        Stats stats = loadStats();
        Map<Long, String> names = workspaceNames();
        List<OpsWorkspaceRow> suspended = workspaces.findAll().stream()
                .filter(Workspace::isSendingSuspended)
                .map(w -> rowOf(w, stats))
                .toList();
        List<OpsCampaignRow> inFlight = campaigns.findInFlight().stream()
                .map(c -> campaignRow(c, names))
                .toList();
        return new OpsSignalsView(
                workspaces.count(),
                workspaces.countCreatedSince(now.minus(Duration.ofDays(7))),
                suspended.size(),
                inFlight.size(),
                messages.countByStatusSince(MessageStatus.FAILED, dayAgo),
                messages.countByStatusSince(MessageStatus.BOUNCED, dayAgo),
                messages.countByStatusSince(MessageStatus.SENT, dayAgo),
                campaigns.countAbortedSince(dayAgo),
                inFlight, suspended);
    }

    /** 퍼널 화면이 보여 주는 주 수. */
    static final int FUNNEL_WEEKS = 8;

    /**
     * 가입→결제 퍼널 — 가입 주별 코호트가 각 단계(인증·연락처·첫 발송·워밍업 졸업·카드·결제)에
     * 지금까지 얼마나 도달했는지와, 유료 워크스페이스 수·월 반복 매출.
     * 월 반복 매출은 자동 결제 대상의 플랜 월정액 합계다(운영자가 부여한 플랜은 청구되지 않으므로 뺀다).
     */
    public io.github.ahrimjang.mail.common.OpsFunnelView funnel() {
        requireOperator();
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        // 이번 주를 포함해 최근 FUNNEL_WEEKS 주 — 주의 시작(월요일 0시)부터 센다
        Instant since = java.time.LocalDate.now(zone)
                .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                .minusWeeks(FUNNEL_WEEKS - 1)
                .atStartOfDay(zone).toInstant();
        long paid = 0;
        for (Map.Entry<String, Long> e : funnel.workspacesByPlan().entrySet()) {
            if (Plan.valueOf(e.getKey()) != Plan.STARTER) {
                paid += e.getValue();
            }
        }
        long billed = 0;
        long revenue = 0;
        for (Map.Entry<String, Long> e : funnel.billedWorkspacesByPlan().entrySet()) {
            Integer price = Plan.valueOf(e.getKey()).monthlyPriceKrw();
            if (price != null && price > 0) {
                billed += e.getValue();
                revenue += (long) price * e.getValue();
            }
        }
        return new io.github.ahrimjang.mail.common.OpsFunnelView(
                funnel.weeklyCohorts(since, zone, SendingWarmupService.WARMUP_THRESHOLD),
                funnel.total(SendingWarmupService.WARMUP_THRESHOLD),
                paid, billed, revenue,
                funnel.byRef(SendingWarmupService.WARMUP_THRESHOLD),
                funnel.byPurpose(SendingWarmupService.WARMUP_THRESHOLD));
    }

    private io.github.ahrimjang.mail.core.port.PaidInterestRepository paidInterests;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPaidInterests(io.github.ahrimjang.mail.core.port.PaidInterestRepository paidInterests) {
        this.paidInterests = paidInterests;
    }

    private io.github.ahrimjang.mail.core.port.ToolUsageRepository toolUsage;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setToolUsage(io.github.ahrimjang.mail.core.port.ToolUsageRepository toolUsage) {
        this.toolUsage = toolUsage;
    }

    /** 공개 도구의 날짜별 사용 횟수 — 최근 60일, 최근 날짜부터. */
    public List<io.github.ahrimjang.mail.common.OpsToolUsageRow> toolUsage() {
        requireOperator();
        if (toolUsage == null) {
            return List.of();
        }
        return toolUsage.findSince(java.time.LocalDate.now().minusDays(60)).stream()
                .map(r -> new io.github.ahrimjang.mail.common.OpsToolUsageRow(r.tool(), r.day().toString(), r.uses()))
                .toList();
    }

    private io.github.ahrimjang.mail.core.port.FeatureInterestRepository featureInterests;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setFeatureInterests(io.github.ahrimjang.mail.core.port.FeatureInterestRepository featureInterests) {
        this.featureInterests = featureInterests;
    }

    /** 기능 알림 신청 명단(변경 내역 페이지 등) — 최근 신청부터. 안내는 운영자가 직접 한다. */
    public List<io.github.ahrimjang.mail.common.OpsFeatureInterestEntry> featureInterests() {
        requireOperator();
        if (featureInterests == null) {
            return List.of();
        }
        return featureInterests.findRecent(1_000).stream()
                .map(e -> new io.github.ahrimjang.mail.common.OpsFeatureInterestEntry(
                        e.feature(), e.email(), e.note(), e.ref(), e.createdAt()))
                .toList();
    }

    /** 유료 요금제 알림 신청 명단 — 최근 신청부터. 안내는 운영자가 직접 한다(자동 발송 없음). */
    public List<io.github.ahrimjang.mail.common.OpsPaidInterestEntry> paidInterests() {
        requireOperator();
        if (paidInterests == null) {
            return List.of();
        }
        return paidInterests.findRecent(1_000).stream()
                .map(e -> new io.github.ahrimjang.mail.common.OpsPaidInterestEntry(e.email(), e.plan(),
                        e.expectedMonthlySends(), e.workspaceId(), e.source(), e.ref(), e.createdAt()))
                .toList();
    }

    /** 가입 대기 신청 명단 — 신청순. 정원을 올린 뒤 운영자가 직접 안내한다(자동 발송 없음). */
    public List<io.github.ahrimjang.mail.common.OpsWaitlistEntry> waitlist() {
        requireOperator();
        return waitlistEntries.findAll(1_000).stream()
                .map(e -> new io.github.ahrimjang.mail.common.OpsWaitlistEntry(e.email(), e.createdAt()))
                .toList();
    }

    public List<OpsAuditEntry> audit(int limit) {
        requireOperator();
        return audit.findRecent(Math.max(1, Math.min(MAX_AUDIT, limit))).stream()
                .map(e -> new OpsAuditEntry(e.getId(), e.getActorEmail(), e.getLoginMethod(), e.getAction(), e.getWorkspaceId(),
                        e.getCampaignId(), e.getDetail(), e.getCreatedAt()))
                .toList();
    }

    // ── 조치 ─────────────────────────────────────────────────────────────

    /** 발송 정지 — 사유 필수. 자동 정지(바운스율)와 같은 컬럼을 쓰므로 게이트 체인이 그대로 막는다. */
    public OpsWorkspaceRow suspend(Long id, String reason) {
        requireOperator();
        String why = requireReason(reason);
        Workspace w = requireWorkspace(id);
        if (w.isSendingSuspended()) {
            throw new IllegalStateException("이미 발송 정지 상태입니다: " + w.getSuspensionReason());
        }
        w.setSendingSuspendedAt(Instant.now());
        w.setSuspensionReason("운영자 정지: " + why);
        workspaces.save(w);
        record(PlatformAuditEntry.SUSPEND, id, null, why);
        notifications.sendingSuspended(id, why);
        log.warn("운영자 발송 정지: workspace={} by={} reason={}", id, ctx.currentUserEmail(), why);
        return rowOf(w, loadStats());
    }

    /** 정지 해제 — 자동 정지든 운영자 정지든. 해제 사유(원인 확인 내용)를 감사 로그에 남긴다. */
    public OpsWorkspaceRow unsuspend(Long id, String reason) {
        requireOperator();
        String why = requireReason(reason);
        Workspace w = requireWorkspace(id);
        if (!w.isSendingSuspended()) {
            throw new IllegalStateException("정지 상태가 아닙니다.");
        }
        String previous = w.getSuspensionReason();
        w.setSendingSuspendedAt(null);
        w.setSuspensionReason(null);
        workspaces.save(w);
        record(PlatformAuditEntry.UNSUSPEND, id, null, why + " (이전: " + previous + ")");
        notifications.sendingResumed(id);
        log.warn("운영자 정지 해제: workspace={} by={} reason={}", id, ctx.currentUserEmail(), why);
        return rowOf(w, loadStats());
    }

    /**
     * 플랜 수동 변경 — 결제 없이 적용한다(보상·체험·장애 보상·엔터프라이즈 계약). 셀프서비스
     * 경로(BillingService)와 달리 엔터프라이즈도 허용하고, 카드 등록도 요구하지 않는다.
     */
    public OpsWorkspaceRow changePlan(Long id, String planName, String reason) {
        requireOperator();
        String why = requireReason(reason);
        Plan target;
        try {
            target = Plan.valueOf(planName == null ? "" : planName.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("알 수 없는 플랜입니다: " + planName);
        }
        Workspace w = requireWorkspace(id);
        Plan before = w.getPlan();
        if (before == target) {
            throw new IllegalStateException("이미 " + target.name() + " 플랜입니다.");
        }
        w.changePlan(target);
        workspaces.save(w);
        // 운영자가 수동으로 정한 플랜은 자동 청구하지 않는다(별도 협의·보상 등) —
        // 테넌트가 다시 셀프서비스로 결제하면 그때 새 주기가 시작된다.
        subscriptions.delete(id);
        record(PlatformAuditEntry.CHANGE_PLAN, id, null, before.name() + " → " + target.name() + ": " + why);
        notifications.planChanged(id, target.name());
        log.info("운영자 플랜 변경: workspace={} {}→{} by={}", id, before, target, ctx.currentUserEmail());
        return rowOf(w, loadStats());
    }

    /** 키 저장소 — 생성자를 건드리지 않으려고 따로 주입받는다(운영에서는 항상 있다). */
    private io.github.ahrimjang.mail.core.port.ApiKeyRepository apiKeys;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setApiKeys(io.github.ahrimjang.mail.core.port.ApiKeyRepository apiKeys) {
        this.apiKeys = apiKeys;
    }

    /** API 키 폐기 — 유출 신고 등. 워크스페이스의 키를 전부 폐기한다. 테넌트는 관리 화면에서 다시 발급한다. */
    public OpsWorkspaceRow revokeApiKey(Long id, String reason) {
        requireOperator();
        String why = requireReason(reason);
        Workspace w = requireWorkspace(id);
        // 이 워크스페이스의 살아 있는 키를 전부 폐기한다(예전 구독 키 컬럼도 함께 비운다)
        int revoked = apiKeys == null ? 0 : apiKeys.revokeAll(id, java.time.Instant.now());
        if (revoked == 0 && w.getApiKey() == null) {
            throw new IllegalStateException("발급된 API 키가 없습니다.");
        }
        w.setApiKey(null);
        workspaces.save(w);
        record(PlatformAuditEntry.REVOKE_API_KEY, id, null, why);
        log.warn("운영자 API 키 폐기: workspace={} by={}", id, ctx.currentUserEmail());
        return rowOf(w, loadStats());
    }

    /** 운영자 발송 중단 — 콘솔의 abort 와 같은 조건부 UPDATE, 소유 검증 대신 감사 기록. */
    public OpsCampaignRow abortCampaign(Long id, String reason) {
        requireOperator();
        String why = requireReason(reason);
        Campaign c = campaigns.findById(id)
                .orElseThrow(() -> new NoSuchElementException("campaign not found: " + id));
        if (!campaigns.abort(id)) {
            throw new IllegalStateException("이미 끝났거나 취소된 캠페인이라 중단할 수 없어요: " + id);
        }
        int canceled = messages.cancelPendingByCampaign(id);
        record(PlatformAuditEntry.ABORT_CAMPAIGN, c.getWorkspaceId(), id, why + " (남은 " + canceled + "건 취소)");
        log.warn("운영자 캠페인 중단: campaign={} workspace={} canceled={} by={}", id, c.getWorkspaceId(),
                canceled, ctx.currentUserEmail());
        Campaign after = campaigns.findById(id).orElse(c);
        return campaignRow(after, workspaceNames());
    }

    // ── 기동 시드 ─────────────────────────────────────────────────────────

    /**
     * 환경변수 목록의 이메일에 운영자 권한을 부여한다(멱등). 권한의 진실은 DB 컬럼이고
     * 환경변수는 부트스트랩일 뿐 — 목록에서 빠져도 회수하지 않는다(회수는 명시적으로).
     *
     * @return 이번에 새로 부여한 수
     */
    public int seedOperators(Collection<String> emails) {
        int granted = 0;
        for (String raw : emails) {
            String email = raw == null ? "" : raw.trim().toLowerCase();
            if (email.isEmpty()) {
                continue;
            }
            // 대소문자 무시 조회 — 가입은 입력한 철자 그대로 저장하는데 여기서는 소문자로
            // 맞춰 비교했다. 환경변수에 대문자가 섞인 주소는 계정이 있어도 못 찾아 권한이
            // 조용히 안 붙었다.
            User u = users.findByEmailIgnoreCase(email).orElse(null);
            if (u == null) {
                log.warn("플랫폼 운영자 시드: 계정 없음 — {} (가입 후 재기동하면 부여됨)", email);
                continue;
            }
            if (u.isPlatformOperator()) {
                continue;
            }
            u.setPlatformRole(User.PLATFORM_OPERATOR);
            users.save(u);
            granted++;
            log.info("플랫폼 운영자 부여: {}", email);
        }
        return granted;
    }

    // ── 내부 ─────────────────────────────────────────────────────────────

    private void requireOperator() {
        if (!ctx.isPlatformOperator()) {
            throw new ForbiddenException("플랫폼 운영자 권한이 필요합니다.");
        }
        // 운영자 권한은 테넌트 경계의 유일한 예외라 일반 계정보다 한 겹 더 본다 — 켜져 있으면
        // 구글 로그인으로 연 세션만 통과한다. 조회·조치 모두 같은 문을 지난다.
        if (requireGoogleLogin && !LoginMethod.GOOGLE.equals(ctx.loginMethod())) {
            throw new ForbiddenException(GOOGLE_LOGIN_REQUIRED);
        }
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("사유를 입력해주세요 — 감사 로그와 테넌트 알림에 남습니다.");
        }
        return reason.trim();
    }

    private Workspace requireWorkspace(Long id) {
        return workspaces.findById(id)
                .orElseThrow(() -> new NoSuchElementException("workspace not found: " + id));
    }

    private void record(String action, Long workspaceId, Long campaignId, String detail) {
        audit.save(PlatformAuditEntry.of(ctx.currentUserEmail(), ctx.loginMethod(), action, workspaceId, campaignId,
                detail.length() > 500 ? detail.substring(0, 500) : detail));
    }

    private Map<Long, String> workspaceNames() {
        return workspaces.findAll().stream()
                .collect(Collectors.toMap(Workspace::getId, Workspace::getName, (a, b) -> a));
    }

    /**
     * 목록 한 장에 필요한 집계를 쿼리 네 번으로 — 이번 달 발송, 30일 시도/바운스/최근 활동,
     * ADMIN·OPERATOR 사용자. 워크스페이스 수만큼 쿼리를 날리지 않기 위한 묶음이다.
     */
    private Stats loadStats() {
        ZoneId zone = ZoneId.systemDefault();
        Instant monthStart = LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant();
        Instant windowStart = Instant.now().minus(BOUNCE_WINDOW);

        Map<Long, Long> monthlySent = new HashMap<>();
        for (WorkspaceStatusCount c : messages.aggregateByWorkspaceSince(monthStart)) {
            if (c.status() == MessageStatus.SENT) {
                monthlySent.merge(c.workspaceId(), c.count(), Long::sum);
            }
        }
        Map<Long, long[]> window = new HashMap<>();   // [attempted, bounced]
        Map<Long, Instant> lastActivity = new HashMap<>();
        for (WorkspaceStatusCount c : messages.aggregateByWorkspaceSince(windowStart)) {
            long[] acc = window.computeIfAbsent(c.workspaceId(), k -> new long[2]);
            if (c.status() == MessageStatus.SENT || c.status() == MessageStatus.BOUNCED) {
                acc[0] += c.count();
            }
            if (c.status() == MessageStatus.BOUNCED) {
                acc[1] += c.count();
            }
            if (c.lastAt() != null) {
                lastActivity.merge(c.workspaceId(), c.lastAt(), (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        List<User> admins = users.findByRole("ADMIN");
        List<User> operators = users.findByRole("OPERATOR");
        Map<Long, User> owner = new HashMap<>();
        for (User u : admins) {
            owner.putIfAbsent(u.getWorkspaceId(), u);   // 가입순 정렬 — 첫 ADMIN 이 소유자
        }
        Map<Long, Long> memberCount = new HashMap<>();
        for (User u : admins) {
            memberCount.merge(u.getWorkspaceId(), 1L, Long::sum);
        }
        for (User u : operators) {
            memberCount.merge(u.getWorkspaceId(), 1L, Long::sum);
        }
        Map<Long, String> pastDue = new HashMap<>();
        for (var sub : subscriptions.findPastDue()) {
            pastDue.put(sub.workspaceId(), sub.nextAttemptAt() != null
                    ? "재시도 " + sub.nextAttemptAt()
                    : "유예 ~" + sub.graceUntil());
        }
        return new Stats(monthlySent, window, lastActivity, owner, memberCount, pastDue);
    }

    private record Stats(Map<Long, Long> monthlySent, Map<Long, long[]> window, Map<Long, Instant> lastActivity,
                         Map<Long, User> owner, Map<Long, Long> memberCount, Map<Long, String> pastDue) {
    }

    private OpsWorkspaceRow rowOf(Workspace w, Stats s) {
        long[] win = s.window().getOrDefault(w.getId(), new long[2]);
        User owner = s.owner().get(w.getId());
        return new OpsWorkspaceRow(
                w.getId(), w.getName(), w.getPlan().name(), w.getCreatedAt(),
                s.memberCount().getOrDefault(w.getId(), 0L),
                owner == null ? null : owner.getEmail(),
                owner != null && owner.isEmailVerified(),
                s.monthlySent().getOrDefault(w.getId(), 0L),
                w.getPlan().monthlySendLimit(),
                win[0], win[1],
                s.lastActivity().get(w.getId()),
                w.getSendingSuspendedAt(), w.getSuspensionReason(),
                w.getBillingKey() != null,
                apiKeys != null ? apiKeys.countActive(w.getId()) > 0 : w.getApiKey() != null,
                s.pastDue().get(w.getId()));
    }

    private OpsCampaignRow campaignRow(Campaign c, Map<Long, String> names) {
        MailMessageRepository.MessageCounts n = messages.countByCampaign(c.getId());
        return new OpsCampaignRow(c.getId(), c.getWorkspaceId(), names.get(c.getWorkspaceId()),
                c.getName(), c.getSubject(), c.getStatus(),
                n.total(), n.sent(), n.failed(), n.bounced(),
                c.getCreatedAt(), c.getEnqueuedAt(), c.getCompletedAt(), c.getCreatedBy());
    }
}
