package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Payment;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.Subscription;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.PaymentGateway;
import io.github.ahrimjang.mail.core.port.PaymentRepository;
import io.github.ahrimjang.mail.core.port.SubscriptionRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingRenewalServiceTest {

    private static final long WS = 7L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 22);
    private static final Clock CLOCK =
            Clock.fixed(TODAY.atTime(10, 5).atZone(ZONE).toInstant(), ZONE);

    @Mock
    private SubscriptionRepository subscriptions;
    @Mock
    private WorkspaceRepository workspaces;
    @Mock
    private PaymentRepository payments;
    @Mock
    private PaymentGateway gateway;
    @Mock
    private BillingNotifier notifier;

    private BillingRenewalService service;
    private Workspace workspace;

    @BeforeEach
    void setUp() {
        service = new BillingRenewalService(subscriptions, workspaces, payments, gateway, notifier, CLOCK);
        workspace = Workspace.of("결제사");
        workspace.setId(WS);
        workspace.setPlan(Plan.STANDARD);
        workspace.setBillingKey("bk-xyz");
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(workspace));
        lenient().when(payments.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(payments.findByOrderId(anyString())).thenReturn(Optional.empty());
    }

    private Subscription due(LocalDate periodDue, int failedAttempts) {
        Subscription sub = new Subscription(WS, periodDue, TODAY, failedAttempts);
        when(subscriptions.findDue(eq(TODAY), any(Instant.class), anyInt())).thenReturn(List.of(sub));
        return sub;
    }

    private void claimWon(Subscription sub) {
        when(subscriptions.claim(eq(sub), eq(TODAY), any(Instant.class), any(Instant.class))).thenReturn(true);
        lenient().when(subscriptions.advance(any(), any())).thenReturn(true);
        lenient().when(subscriptions.recordFailure(any(), any())).thenReturn(true);
    }

    @Test
    void dueSubscription_isChargedAtTheCurrentPlanPrice_andThePeriodAdvancesOneMonth() {
        Subscription sub = due(TODAY, 0);
        claimWon(sub);
        when(gateway.chargeBilling("bk-xyz", "ws-7", 9_900, "ws7-renew-20270122-0",
                "Outpace STANDARD 플랜 (월 갱신)")).thenReturn("pay-1");

        BillingRenewalService.Result result = service.renewDue();

        assertThat(result.charged()).isEqualTo(1);
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("APPROVED");
        assertThat(saved.getValue().getOrderId()).isEqualTo("ws7-renew-20270122-0");
        verify(subscriptions).advance(sub, LocalDate.of(2027, 2, 22));
        verify(notifier).renewed(WS, Plan.STANDARD, 9_900, LocalDate.of(2027, 2, 22));
    }

    @Test
    void losingTheClaim_meansAnotherWorkerIsCharging_soThisOneDoesNothing() {
        Subscription sub = due(TODAY, 0);
        when(subscriptions.claim(eq(sub), eq(TODAY), any(Instant.class), any(Instant.class))).thenReturn(false);

        BillingRenewalService.Result result = service.renewDue();

        assertThat(result.charged()).isZero();
        verify(gateway, never()).chargeBilling(any(), any(), anyInt(), any(), any());
        verify(payments, never()).save(any());
    }

    @Test
    void anAttemptAlreadyApprovedInTheLedger_isNotChargedAgain_onlyThePeriodIsAdvanced() {
        // 청구·원장 저장 뒤 주기 반영 전에 워커가 죽은 경우의 재시도
        Subscription sub = due(TODAY, 0);
        claimWon(sub);
        when(payments.findByOrderId("ws7-renew-20270122-0")).thenReturn(Optional.of(
                Payment.approved(WS, "ws7-renew-20270122-0", Plan.STANDARD, 9_900, "pay-1")));

        service.renewDue();

        verify(gateway, never()).chargeBilling(any(), any(), anyInt(), any(), any());
        verify(payments, never()).save(any());
        verify(subscriptions).advance(sub, LocalDate.of(2027, 2, 22));
    }

    @Test
    void aDecline_isRecordedAsFailed_andRetriedThreeDaysLater() {
        Subscription sub = due(TODAY, 0);
        claimWon(sub);
        when(gateway.chargeBilling(any(), any(), anyInt(), any(), any()))
                .thenThrow(new PaymentGateway.PaymentGatewayException("한도 초과"));

        BillingRenewalService.Result result = service.renewDue();

        assertThat(result.declined()).isEqualTo(1);
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("FAILED");
        assertThat(saved.getValue().getFailReason()).isEqualTo("한도 초과");
        verify(subscriptions).recordFailure(sub, TODAY.plusDays(3));
        verify(notifier).declined(WS, Plan.STANDARD, 9_900, "한도 초과", TODAY.plusDays(3));
        verify(subscriptions, never()).advance(any(), any());
    }

    @Test
    void eachRetry_usesItsOwnOrderId_soADeclinedOrderIsNeverReused() {
        Subscription sub = due(LocalDate.of(2027, 1, 16), 2);
        claimWon(sub);
        when(gateway.chargeBilling(any(), any(), anyInt(), eq("ws7-renew-20270116-2"), any()))
                .thenReturn("pay-2");

        service.renewDue();

        // 늦게 결제돼도 주기의 닻(16일)은 유지된다
        verify(subscriptions).advance(sub, LocalDate.of(2027, 2, 16));
    }

    @Test
    void afterTheLastRetryIsDeclined_noFurtherAttemptIsScheduled() {
        Subscription sub = due(LocalDate.of(2027, 1, 13), BillingRenewalService.MAX_RETRIES);
        claimWon(sub);
        when(gateway.chargeBilling(any(), any(), anyInt(), any(), any()))
                .thenThrow(new PaymentGateway.PaymentGatewayException("정지된 카드"));

        service.renewDue();

        verify(subscriptions).recordFailure(sub, null);
    }

    @Test
    void anUnknownOutcome_isNotRecordedAsFailed_andKeepsTheSameOrderIdForTheNextRun() {
        // 타임아웃이면 청구가 됐을 수도 있다 — 실패로 적고 새 주문번호로 넘어가면 이중 청구가 된다
        Subscription sub = due(TODAY, 0);
        claimWon(sub);
        when(gateway.chargeBilling(any(), any(), anyInt(), any(), any()))
                .thenThrow(new PaymentGateway.PaymentGatewayUnavailableException("결제 서버와 통신하지 못했습니다."));

        BillingRenewalService.Result result = service.renewDue();

        assertThat(result.deferred()).isEqualTo(1);
        verify(payments, never()).save(any());
        verify(subscriptions, never()).recordFailure(any(), any());
        verify(subscriptions, never()).advance(any(), any());
        verify(subscriptions).release(sub);
    }

    @Test
    void aLongOverdueSubscription_isChargedOnce_andTheNewPeriodStartsToday() {
        // 스케줄러가 석 달 꺼져 있었다 — 밀린 달을 소급 청구하지 않는다
        Subscription sub = due(LocalDate.of(2026, 10, 5), 0);
        claimWon(sub);
        when(gateway.chargeBilling(any(), any(), anyInt(), any(), any())).thenReturn("pay-1");

        service.renewDue();

        verify(subscriptions).advance(sub, TODAY.plusMonths(1));
    }

    @Test
    void aWorkspaceNoLongerOnAPaidPlan_isDroppedWithoutCharging() {
        workspace.setPlan(Plan.STARTER);
        Subscription sub = due(TODAY, 0);
        claimWon(sub);

        service.renewDue();

        verify(gateway, never()).chargeBilling(any(), any(), anyInt(), any(), any());
        verify(subscriptions).delete(WS);
    }

    @Test
    void aSaveFailureAfterCharging_leavesTheClaimInPlace_andDoesNotStopTheBatch() {
        // 원장 저장이 실패하면 주기를 넘기지 않는다 — 30분 뒤 같은 주문번호로 다시 물어 복구
        Subscription sub = due(TODAY, 0);
        claimWon(sub);
        when(gateway.chargeBilling(any(), any(), anyInt(), any(), any())).thenReturn("pay-1");
        when(payments.save(any())).thenThrow(new RuntimeException("db down"));

        BillingRenewalService.Result result = service.renewDue();

        assertThat(result.deferred()).isEqualTo(1);
        verify(subscriptions, never()).advance(any(), any());
        verify(subscriptions, never()).release(any());
        verify(subscriptions, never()).recordFailure(any(), any());
    }

    @Test
    void endOfMonthDueDates_clampToTheShorterMonth() {
        assertThat(BillingRenewalService.nextDue(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 1, 31)))
                .isEqualTo(LocalDate.of(2027, 2, 28));
    }
}
