package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.PaymentView;
import io.github.ahrimjang.mail.common.PlanChangeResult;
import io.github.ahrimjang.mail.core.domain.Payment;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.PaymentGateway;
import io.github.ahrimjang.mail.core.port.PaymentRepository;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * 결제 유스케이스 — 카드 등록(빌링키 발급)과 플랜 변경.
 *
 * <p>정책(BILLING-policy 5절): 상향은 즉시 결제 후 즉시 적용, 하향은 새 플랜 한도를
 * 이미 초과 사용 중이면 불가. 결제 시도는 성공/실패 모두 {@code payments} 원장에
 * 남는다. 상향 결제가 승인되면 그날부터 한 달짜리 구독 주기가 시작되고, 이후의
 * 월 갱신 청구는 {@link BillingRenewalService}(워커)가 맡는다.
 */
@Service
public class BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    private final WorkspaceRepository workspaces;
    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final ContactRepository contacts;
    private final UserRepository users;
    private final SubscriptionRepository subscriptions;
    private final BillingRenewalService renewals;
    private final WorkspaceContext ctx;

    public BillingService(WorkspaceRepository workspaces, PaymentRepository payments,
                          PaymentGateway gateway, ContactRepository contacts,
                          UserRepository users, SubscriptionRepository subscriptions,
                          BillingRenewalService renewals, WorkspaceContext ctx) {
        this.renewals = renewals;
        this.subscriptions = subscriptions;
        this.workspaces = workspaces;
        this.payments = payments;
        this.gateway = gateway;
        this.contacts = contacts;
        this.users = users;
        this.ctx = ctx;
    }

    /**
     * 유료 요금제가 열려 있는가. 꺼져 있는 동안에는 유료 요금제로의 상향과, 무료 워크스페이스의
     * 결제 카드 등록을 받지 않는다(화면은 알림 신청으로 바뀐다). 이미 유료 요금제인 워크스페이스의
     * 요금제·갱신·하향·해지·카드 교체는 이 값과 무관하게 그대로다. 운영자의 수동 부여(/ops)도 그대로다.
     */
    private boolean paidPlansOpen;

    @org.springframework.beans.factory.annotation.Autowired
    public void setPaidPlansOpen(
            @org.springframework.beans.factory.annotation.Value("${app.billing.paid-plans-open:false}") boolean open) {
        this.paidPlansOpen = open;
    }

    private static boolean isPaid(Plan plan) {
        return plan.monthlyPriceKrw() == null || plan.monthlyPriceKrw() > 0;
    }

    /** PG 위젯에 넘길 고객 식별자 — 워크스페이스에 결정적으로 대응(별도 저장 불필요). */
    public String customerKey() {
        return "ws-" + ctx.currentWorkspaceId();
    }

    /** 카드 등록 완료(authKey)를 빌링키로 교환해 보관한다 (ADMIN). */
    public void registerCard(String authKey) {
        requireAdmin();
        if (authKey == null || authKey.isBlank()) {
            throw new IllegalArgumentException("authKey is required");
        }
        Workspace workspace = requireWorkspace();
        if (!paidPlansOpen && !isPaid(workspace.getPlan())) {
            // 무료 워크스페이스가 카드를 등록할 이유는 유료 상향뿐이다
            throw new PaidPlansClosedException();
        }
        String billingKey;
        try {
            billingKey = gateway.issueBillingKey(customerKey(), authKey);
        } catch (PaymentGateway.PaymentGatewayException e) {
            // PG 거절 사유를 409 로 표면화 — 감싸지 않으면 /error 재디스패치가
            // 시큐리티에 막혀 빈 401 로 둔갑한다
            throw new IllegalStateException("카드 등록에 실패했습니다: " + e.getMessage());
        }
        workspace.setBillingKey(billingKey);
        workspaces.save(workspace);
        log.info("빌링키 등록: workspace={}", workspace.getId());
        // 결제가 밀려 있었다면 새 카드로 바로 한 번 청구한다 — 다음 재시도일까지 기다리게 하지 않는다
        if (renewals.retryAfterCardChange(workspace.getId())) {
            log.info("카드 교체 후 미납 결제 정상화: workspace={}", workspace.getId());
        }
    }

    /**
     * 플랜 변경. 상향이면 새 플랜 월정액을 즉시 청구하고(성공 시에만 적용) 예약은 지운다.
     * 하향·해지는 유료 구독이면 <b>다음 결제일로 예약</b>한다 — 이미 낸 주기를 버리게 하지 않는다
     * (BILLING-policy 5절). 자동 결제 대상이 아닌 플랜(운영자 부여 등)이거나 결제일이 이미
     * 지났으면 기다릴 주기가 없으므로 즉시 적용한다. 어느 쪽이든 새 플랜 한도를 이미 넘겨
     * 쓰고 있으면 거부한다.
     */
    public PlanChangeResult changePlan(String planName) {
        requireAdmin();
        Plan target;
        try {
            target = Plan.valueOf(planName);
        } catch (Exception e) {
            throw new IllegalArgumentException("unknown plan: " + planName);
        }
        if (target == Plan.ENTERPRISE) {
            throw new IllegalArgumentException("엔터프라이즈는 도입 문의로 진행됩니다.");
        }
        Workspace workspace = requireWorkspace();
        Plan current = workspace.getPlan();
        if (target == current) {
            throw new IllegalStateException("이미 " + target.name() + " 플랜을 사용 중입니다.");
        }

        if (target.ordinal() < current.ordinal()) {
            assertDowngradeFits(workspace, target);
            java.time.LocalDate today = java.time.LocalDate.now();
            var subscription = subscriptions.find(workspace.getId()).orElse(null);
            if (subscription != null && subscription.periodDue().isAfter(today)
                    && subscriptions.setPendingPlan(workspace.getId(), target)) {
                log.info("플랜 변경 예약: workspace={} {}→{} 적용일={}",
                        workspace.getId(), current, target, subscription.periodDue());
                return new PlanChangeResult(null, target.name(), subscription.periodDue().toString());
            }
            applyPlan(workspace, target);
            if (target.monthlyPriceKrw() == null || target.monthlyPriceKrw() <= 0) {
                // 무료로 내려갔다 — 자동 청구 대상에서 뺀다
                subscriptions.delete(workspace.getId());
            } else {
                subscriptions.setPendingPlan(workspace.getId(), null);
            }
            return new PlanChangeResult(null, null, null);
        }

        // 상향 — 결제 성공이 플랜 적용의 전제
        if (!paidPlansOpen) {
            throw new PaidPlansClosedException();
        }
        if (workspace.getBillingKey() == null) {
            throw new IllegalStateException("먼저 결제 카드를 등록해주세요.");
        }
        int amount = target.monthlyPriceKrw();
        String orderId = "ws%d-%s-%s".formatted(
                workspace.getId(), target.name(), UUID.randomUUID().toString().substring(0, 8));
        try {
            String paymentKey = gateway.chargeBilling(workspace.getBillingKey(), customerKey(),
                    amount, orderId, "Outpace " + target.name() + " 플랜");
            Payment receipt = payments.save(
                    Payment.approved(workspace.getId(), orderId, target, amount, paymentKey));
            applyPlan(workspace, target);
            // 오늘 결제분이 한 달치 — 다음 갱신일은 한 달 뒤(진행 중이던 재시도도 초기화)
            subscriptions.start(workspace.getId(), java.time.LocalDate.now().plusMonths(1));
            log.info("플랜 상향 결제 승인: workspace={} plan={} amount={}", workspace.getId(), target, amount);
            return new PlanChangeResult(toView(receipt), null, null);
        } catch (PaymentGateway.PaymentGatewayException e) {
            payments.save(Payment.failed(workspace.getId(), orderId, target, amount, e.getMessage()));
            throw new IllegalStateException("결제에 실패했습니다: " + e.getMessage());
        }
    }

    /** 예약해 둔 해지·하향을 취소한다 (ADMIN) — 지금 플랜을 계속 쓴다. */
    public void cancelScheduledChange() {
        requireAdmin();
        subscriptions.setPendingPlan(ctx.currentWorkspaceId(), null);
    }

    /**
     * 등록 카드를 지운다 (ADMIN). 유료 구독이 이어지는 동안은 지울 수 없다 — 다음 결제가
     * 반드시 실패하게 되므로. 해지를 예약했거나 자동 결제 대상이 아니면 지울 수 있다.
     * 우리 쪽 빌링키만 버린다(카드 정보는 처음부터 PG 에만 있다).
     */
    public void removeCard() {
        requireAdmin();
        Workspace workspace = requireWorkspace();
        var subscription = subscriptions.find(workspace.getId()).orElse(null);
        if (subscription != null && subscription.pendingPlan() != Plan.STARTER) {
            throw new IllegalStateException("유료 플랜을 이용 중에는 카드를 삭제할 수 없어요. 먼저 해지를 예약해주세요.");
        }
        workspace.setBillingKey(null);
        workspaces.save(workspace);
        log.info("빌링키 삭제: workspace={}", workspace.getId());
    }

    /**
     * 콘솔 배너용 결제 상태 — 멤버 누구나 본다(배너는 전원에게 보이되 조치는 ADMIN 이 한다).
     * 자동 갱신 대상이 아니면 status 가 null.
     */
    public io.github.ahrimjang.mail.common.BillingStatusView status() {
        return subscriptions.find(ctx.currentWorkspaceId())
                .map(s -> new io.github.ahrimjang.mail.common.BillingStatusView(
                        s.isPastDue() ? "PAST_DUE" : "ACTIVE",
                        s.periodDue().toString(),
                        s.isPastDue() && s.nextAttemptAt() != null ? s.nextAttemptAt().toString() : null,
                        s.graceUntil() == null ? null : s.graceUntil().toString()))
                .orElse(new io.github.ahrimjang.mail.common.BillingStatusView(null, null, null, null));
    }

    /** 결제 이력 (ADMIN) — 성공/실패 전부, 최신부터. */
    public List<PaymentView> paymentHistory() {
        requireAdmin();
        return payments.findByWorkspace(ctx.currentWorkspaceId()).stream()
                .map(BillingService::toView)
                .toList();
    }

    /** 하향 대상 플랜의 한도를 이미 넘겨 쓰고 있으면 하향 불가 (BILLING-policy 5절). */
    private void assertDowngradeFits(Workspace workspace, Plan target) {
        if (target.contactLimit() != null
                && contacts.countByWorkspace(workspace.getId()) > target.contactLimit()) {
            throw new IllegalStateException(String.format(
                    "연락처가 %s 플랜 한도(%,d명)를 넘어 하향할 수 없어요. 먼저 연락처를 정리해주세요.",
                    target.name(), target.contactLimit()));
        }
        if (target.memberLimit() != null
                && users.countByWorkspaceId(workspace.getId()) > target.memberLimit()) {
            throw new IllegalStateException(String.format(
                    "멤버가 %s 플랜 한도(%d명)를 넘어 하향할 수 없어요. 먼저 멤버를 정리해주세요.",
                    target.name(), target.memberLimit()));
        }
    }

    private void applyPlan(Workspace workspace, Plan target) {
        // 속도 상한 클램프는 도메인 규칙(운영자 수동 변경과 공유)
        workspace.changePlan(target);
        workspaces.save(workspace);
    }

    private static PaymentView toView(Payment p) {
        return new PaymentView(p.getOrderId(), p.getPlan().name(), p.getAmountKrw(),
                p.getStatus(), p.getFailReason(), p.getCreatedAt());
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
}
