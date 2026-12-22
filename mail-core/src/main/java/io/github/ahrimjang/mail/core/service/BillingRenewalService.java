package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Payment;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.Subscription;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.PaymentGateway;
import io.github.ahrimjang.mail.core.port.PaymentRepository;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * 월 자동 갱신 청구 — 갱신일이 된 유료 구독을 빌링키로 청구한다(워커 스케줄러가 호출).
 * 워커 경로라 {@code WorkspaceContext} 를 쓰지 않는다: 대상은 구독 행에서 나온다.
 *
 * <p><b>이중 청구가 없다는 근거는 세 겹이다.</b>
 * <ol>
 *   <li><b>claim</b> — 조회한 상태(주기·시도 차수) 그대로일 때만 잡히는 조건부 UPDATE.
 *       워커가 여럿이어도 한 시도는 한 워커만 수행한다.</li>
 *   <li><b>결정적 주문번호</b> — {@code ws{id}-renew-{갱신일}-{시도 차수}}. 같은 시도는
 *       언제 누가 다시 해도 같은 주문번호이고, 이 값이 PG 의 멱등 키다. 청구 직후
 *       워커가 죽어 결과를 못 적었어도, 재시도는 새 청구가 아니라 처음 결과를 받는다.</li>
 *   <li><b>원장 선확인</b> — PG 를 부르기 전에 그 주문번호가 원장에 있는지 본다.
 *       있으면 청구는 건너뛰고 주기 상태만 맞춘다(원장 저장과 주기 전진 사이에서
 *       죽은 경우의 복구).</li>
 * </ol>
 *
 * <p>거절(카드 한도·정지 등)은 원장에 FAILED 로 남기고 {@value #RETRY_INTERVAL_DAYS}일 뒤
 * 다시 시도한다(최대 {@value #MAX_RETRIES}회 — BILLING-policy 6절). 통신 장애처럼
 * <b>결과를 알 수 없는 실패는 거절이 아니다</b>: 실패로 적지 않고 시도 차수도 올리지
 * 않은 채 claim 만 풀어, 다음 실행이 같은 주문번호로 다시 묻게 한다.
 */
@Service
public class BillingRenewalService {

    private static final Logger log = LoggerFactory.getLogger(BillingRenewalService.class);

    /** 거절 후 재시도 간격(일)과 횟수 — 첫 시도 + 재시도 3회 = 주기당 최대 4번. */
    static final int RETRY_INTERVAL_DAYS = 3;
    static final int MAX_RETRIES = 3;
    /** 한 번 실행에 처리할 구독 수 상한 — 남은 것은 다음 실행(매시)이 이어받는다. */
    static final int BATCH_LIMIT = 100;
    /**
     * claim 이 이보다 오래되면 죽은 워커의 것으로 보고 다시 잡는다. PG 타임아웃(15초)보다
     * 충분히 길어야 한다 — 짧으면 살아 있는 워커와 같은 시도를 동시에 수행한다
     * (그래도 주문번호가 같아 PG 가 한 번만 청구하지만, 굳이 기대지 않는다).
     */
    static final Duration STALE_CLAIM = Duration.ofMinutes(30);

    private final SubscriptionRepository subscriptions;
    private final WorkspaceRepository workspaces;
    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final BillingNotifier notifier;
    private final Clock clock;

    // 생성자가 둘(운영용/테스트용 Clock 주입)이라 Spring 이 고를 쪽을 명시해야 한다
    @Autowired
    public BillingRenewalService(SubscriptionRepository subscriptions, WorkspaceRepository workspaces,
                                 PaymentRepository payments, PaymentGateway gateway,
                                 BillingNotifier notifier) {
        this(subscriptions, workspaces, payments, gateway, notifier, Clock.systemDefaultZone());
    }

    BillingRenewalService(SubscriptionRepository subscriptions, WorkspaceRepository workspaces,
                          PaymentRepository payments, PaymentGateway gateway,
                          BillingNotifier notifier, Clock clock) {
        this.notifier = notifier;
        this.subscriptions = subscriptions;
        this.workspaces = workspaces;
        this.payments = payments;
        this.gateway = gateway;
        this.clock = clock;
    }

    /** 실행 한 번의 결과 — 로그·테스트용. */
    public record Result(int charged, int declined, int deferred) {
    }

    /** 오늘 시도일이 된 구독을 전부 처리한다. 몇 번을 겹쳐 불러도 결과가 같다. */
    public Result renewDue() {
        LocalDate today = LocalDate.now(clock);
        Instant now = clock.instant();
        Instant staleBefore = now.minus(STALE_CLAIM);

        subscriptions.deleteForFreePlans();
        List<Subscription> due = subscriptions.findDue(today, staleBefore, BATCH_LIMIT);
        int charged = 0, declined = 0, deferred = 0;
        for (Subscription sub : due) {
            try {
                if (!subscriptions.claim(sub, today, now, staleBefore)) {
                    continue;   // 다른 워커가 먼저 잡았다
                }
                switch (renew(sub, today)) {
                    case CHARGED -> charged++;
                    case DECLINED -> declined++;
                    case DEFERRED -> deferred++;
                    case SKIPPED -> { }
                }
            } catch (Exception e) {
                // 한 워크스페이스의 문제가 나머지 청구를 막지 않게 한다. claim 은 남겨 둔다 —
                // 30분 뒤 같은 주문번호로 재시도되므로 결과는 PG·원장에서 다시 맞춰진다.
                log.error("자동 갱신 처리 실패: workspace={} due={}", sub.workspaceId(), sub.periodDue(), e);
                deferred++;
            }
        }
        if (charged + declined + deferred > 0) {
            log.info("자동 갱신 청구: 승인 {} · 거절 {} · 보류 {}", charged, declined, deferred);
        }
        return new Result(charged, declined, deferred);
    }

    private enum Outcome { CHARGED, DECLINED, DEFERRED, SKIPPED }

    private Outcome renew(Subscription sub, LocalDate today) {
        Workspace workspace = workspaces.findById(sub.workspaceId()).orElse(null);
        Plan plan = workspace == null ? null : workspace.getPlan();
        Integer price = plan == null ? null : plan.monthlyPriceKrw();
        if (price == null || price <= 0) {
            // 무료·협의 플랜으로 바뀌었다 — 자동 청구 대상이 아니다
            subscriptions.delete(sub.workspaceId());
            return Outcome.SKIPPED;
        }

        String orderId = orderId(sub);
        Optional<Payment> settled = payments.findByOrderId(orderId);
        if (settled.isPresent()) {
            // 이 시도는 이미 끝났다(원장 저장 뒤 주기 반영 전에 중단) — 청구 없이 상태만 맞춘다
            if ("APPROVED".equals(settled.get().getStatus())) {
                subscriptions.advance(sub, nextDue(sub.periodDue(), today));
                return Outcome.CHARGED;
            }
            subscriptions.recordFailure(sub, nextAttempt(sub, today));
            return Outcome.DECLINED;
        }

        if (workspace.getBillingKey() == null) {
            // 유료 구독인데 결제 수단이 없다 — PG 를 부를 수 없으니 거절과 같게 다룬다
            payments.save(Payment.failed(workspace.getId(), orderId, plan, price, "등록된 결제 카드가 없습니다."));
            subscriptions.recordFailure(sub, nextAttempt(sub, today));
            return Outcome.DECLINED;
        }

        try {
            String paymentKey = gateway.chargeBilling(workspace.getBillingKey(),
                    "ws-" + workspace.getId(), price, orderId, "Outpace " + plan.name() + " 플랜 (월 갱신)");
            payments.save(Payment.approved(workspace.getId(), orderId, plan, price, paymentKey));
            LocalDate next = nextDue(sub.periodDue(), today);
            // 안내는 주기 전진의 승자만 보낸다 — 같은 결제의 영수증이 두 번 나가지 않게
            if (subscriptions.advance(sub, next)) {
                notifier.renewed(workspace.getId(), plan, price, next);
            }
            log.info("자동 갱신 승인: workspace={} plan={} amount={} 다음 갱신일={}",
                    workspace.getId(), plan, price, next);
            return Outcome.CHARGED;
        } catch (PaymentGateway.PaymentGatewayUnavailableException e) {
            // 청구됐는지 알 수 없다 — 실패로 적지 않는다. 같은 주문번호로 다음 실행이 다시 묻는다.
            subscriptions.release(sub);
            log.warn("자동 갱신 보류(결과 불명): workspace={} order={} — {}",
                    workspace.getId(), orderId, e.getMessage());
            return Outcome.DEFERRED;
        } catch (PaymentGateway.PaymentGatewayException e) {
            payments.save(Payment.failed(workspace.getId(), orderId, plan, price, e.getMessage()));
            LocalDate retryAt = nextAttempt(sub, today);
            if (subscriptions.recordFailure(sub, retryAt)) {
                notifier.declined(workspace.getId(), plan, price, e.getMessage(), retryAt);
            }
            log.warn("자동 갱신 거절: workspace={} order={} 사유={} 다음 시도={}",
                    workspace.getId(), orderId, e.getMessage(), retryAt == null ? "없음(소진)" : retryAt);
            return Outcome.DECLINED;
        }
    }

    /** 시도마다 유일하고, 같은 시도면 항상 같은 주문번호 — PG 멱등 키로 쓰인다. */
    static String orderId(Subscription sub) {
        return "ws%d-renew-%s-%d".formatted(sub.workspaceId(),
                sub.periodDue().format(DateTimeFormatter.BASIC_ISO_DATE), sub.failedAttempts());
    }

    /**
     * 다음 갱신일 = 이번 갱신일 + 1개월. 단 그 날짜가 이미 지났으면(스케줄러가 오래 꺼져
     * 있었거나 재시도 끝에 늦게 결제됨) 오늘부터 한 달 — <b>밀린 달을 소급 청구하지 않는다.</b>
     */
    static LocalDate nextDue(LocalDate periodDue, LocalDate today) {
        LocalDate next = periodDue.plusMonths(1);
        return next.isAfter(today) ? next : today.plusMonths(1);
    }

    /** 이번 거절 뒤의 다음 시도일 — 재시도를 다 썼으면 null. */
    private static LocalDate nextAttempt(Subscription sub, LocalDate today) {
        return sub.failedAttempts() >= MAX_RETRIES ? null : today.plusDays(RETRY_INTERVAL_DAYS);
    }
}
