package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.PaymentView;
import io.github.ahrimjang.mail.core.domain.Payment;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.PaymentGateway;
import io.github.ahrimjang.mail.core.port.PaymentRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingServiceTest {

    private static final long WS = 7L;

    @Mock
    private WorkspaceRepository workspaces;
    @Mock
    private PaymentRepository payments;
    @Mock
    private PaymentGateway gateway;
    @Mock
    private ContactRepository contacts;
    @Mock
    private UserRepository users;
    @Mock
    private WorkspaceContext ctx;

    @Mock io.github.ahrimjang.mail.core.port.SubscriptionRepository subscriptions;
    @Mock BillingRenewalService renewals;
    @InjectMocks
    private BillingService service;

    private Workspace workspace;

    @BeforeEach
    void setUp() {
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        lenient().when(ctx.isAdmin()).thenReturn(true);
        service.setPaidPlansOpen(true);   // 기존 시나리오는 유료 요금제가 열린 상태 기준
        workspace = Workspace.of("결제사");
        workspace.setId(WS);
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(workspace));
        lenient().when(payments.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void registerCard_exchangesTheAuthKeyAndStoresTheBillingKey() {
        when(gateway.issueBillingKey("ws-7", "auth-123")).thenReturn("bk-xyz");

        service.registerCard("auth-123");

        assertThat(workspace.getBillingKey()).isEqualTo("bk-xyz");
        verify(workspaces).save(workspace);
        verify(renewals).retryAfterCardChange(WS);   // 밀린 결제가 있으면 새 카드로 바로 청구
    }

    @Test
    void whilePaidPlansAreClosed_anUpgradeIsRefused_evenWithACard_andNothingIsCharged() {
        service.setPaidPlansOpen(false);
        workspace.setBillingKey("bk-xyz");

        assertThatThrownBy(() -> service.changePlan("STANDARD")).isInstanceOf(PaidPlansClosedException.class);

        assertThat(workspace.getPlan()).isEqualTo(Plan.STARTER);
        verify(gateway, never()).chargeBilling(any(), any(), anyInt(), any(), any());
        verify(payments, never()).save(any());
    }

    @Test
    void whilePaidPlansAreClosed_aFreeWorkspaceCannotRegisterACard() {
        service.setPaidPlansOpen(false);

        assertThatThrownBy(() -> service.registerCard("auth-123")).isInstanceOf(PaidPlansClosedException.class);

        verify(gateway, never()).issueBillingKey(any(), any());
    }

    @Test
    void whilePaidPlansAreClosed_anAlreadyPaidWorkspaceKeepsItsPlan_andCanStillReplaceItsCard() {
        service.setPaidPlansOpen(false);
        workspace.changePlan(Plan.STANDARD);
        when(gateway.issueBillingKey("ws-7", "auth-123")).thenReturn("bk-new");

        service.registerCard("auth-123");

        assertThat(workspace.getPlan()).isEqualTo(Plan.STANDARD);
        assertThat(workspace.getBillingKey()).isEqualTo("bk-new");
        // 더 높은 유료 요금제로 올리는 것만 막힌다
        assertThatThrownBy(() -> service.changePlan("PRO")).isInstanceOf(PaidPlansClosedException.class);
        assertThat(workspace.getPlan()).isEqualTo(Plan.STANDARD);
    }

    @Test
    void upgrade_withoutACard_isRefusedBeforeAnyGatewayCall() {
        assertThatThrownBy(() -> service.changePlan("STANDARD"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("카드");
        verify(gateway, never()).chargeBilling(any(), any(), anyInt(), any(), any());
    }

    @Test
    void upgrade_chargesFirst_thenAppliesThePlan_andRecordsTheReceipt() {
        workspace.setBillingKey("bk-xyz");
        when(gateway.chargeBilling(eq("bk-xyz"), eq("ws-7"), eq(9_900), anyString(), anyString()))
                .thenReturn("pay-1");

        PaymentView receipt = service.changePlan("STANDARD").receipt();

        assertThat(workspace.getPlan()).isEqualTo(Plan.STANDARD);
        assertThat(receipt.amountKrw()).isEqualTo(9_900);
        assertThat(receipt.status()).isEqualTo("APPROVED");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getPaymentKey()).isEqualTo("pay-1");        // 결제일부터 한 달짜리 구독 주기가 시작된다 — 이후 갱신은 워커가 청구
        verify(subscriptions).start(WS, java.time.LocalDate.now().plusMonths(1));
    }

    @Test
    void upgrade_whenTheChargeIsDeclined_recordsTheFailure_andKeepsTheOldPlan() {
        workspace.setBillingKey("bk-xyz");
        when(gateway.chargeBilling(any(), any(), anyInt(), any(), any()))
                .thenThrow(new PaymentGateway.PaymentGatewayException("한도 초과"));

        assertThatThrownBy(() -> service.changePlan("PRO"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("한도 초과");

        assertThat(workspace.getPlan()).isEqualTo(Plan.STARTER);   // 플랜 미적용
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());                    // 실패도 원장에 남는다
        assertThat(saved.getValue().getStatus()).isEqualTo("FAILED");
        verify(workspaces, never()).save(any());
    }

    @Test
    void downgrade_appliesWithoutCharging_andClampsTheSendRateToTheNewCap() {
        workspace.setPlan(Plan.PRO);
        workspace.setSendRatePerSec(50);
        when(contacts.countByWorkspace(WS)).thenReturn(100L);
        when(users.countByWorkspaceId(WS)).thenReturn(1L);

        PaymentView receipt = service.changePlan("STARTER").receipt();

        assertThat(receipt).isNull();                              // 무결제
        assertThat(workspace.getPlan()).isEqualTo(Plan.STARTER);
        assertThat(workspace.getSendRatePerSec()).isEqualTo(5);    // 상한으로 재조정
        verify(subscriptions).delete(WS);                          // 무료 전환 = 자동 청구 중단
        verify(gateway, never()).chargeBilling(any(), any(), anyInt(), any(), any());
    }

    @Test
    void aLargeList_doesNotBlockGoingBackToTheFreePlan() {
        // 연락처 한도는 전 플랜 같다 — 2만 명 명단을 가진 워크스페이스도 무료 플랜으로 내려갈 수 있다
        workspace.setPlan(Plan.PRO);
        when(contacts.countByWorkspace(WS)).thenReturn(20_000L);
        when(users.countByWorkspaceId(WS)).thenReturn(1L);

        service.changePlan("STARTER");

        assertThat(workspace.getPlan()).isEqualTo(Plan.STARTER);
    }

    @Test
    void downgrade_isBlockedWhenUsageExceedsTheTargetLimits() {
        workspace.setPlan(Plan.PRO);
        when(contacts.countByWorkspace(WS)).thenReturn(60_000L);   // 연락처 한도 50,000 초과

        assertThatThrownBy(() -> service.changePlan("STARTER"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("연락처");
        assertThat(workspace.getPlan()).isEqualTo(Plan.PRO);
    }

    @Test
    void enterprise_goesThroughSalesNotSelfServe() {
        assertThatThrownBy(() -> service.changePlan("ENTERPRISE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("문의");
    }

    @Test
    void changingToTheCurrentPlan_isRejected() {
        assertThatThrownBy(() -> service.changePlan("STARTER"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("이미");
    }

    // ── 해지·하향 예약, 카드 삭제 ─────────────────────────────────────────

    private void paidSubscription(Plan pending) {
        workspace.setPlan(Plan.PRO);
        workspace.setBillingKey("bk-xyz");
        when(subscriptions.find(WS)).thenReturn(Optional.of(new io.github.ahrimjang.mail.core.domain.Subscription(
                WS, java.time.LocalDate.now().plusDays(10), java.time.LocalDate.now().plusDays(10), 0, null, pending)));
    }

    @Test
    void cancelingAPaidSubscription_isScheduledForTheNextBillingDate_andThePlanStaysUntilThen() {
        paidSubscription(null);
        when(contacts.countByWorkspace(WS)).thenReturn(100L);
        when(users.countByWorkspaceId(WS)).thenReturn(1L);
        when(subscriptions.setPendingPlan(WS, Plan.STARTER)).thenReturn(true);

        var result = service.changePlan("STARTER");

        assertThat(result.scheduledPlan()).isEqualTo("STARTER");
        assertThat(result.effectiveDate()).isEqualTo(java.time.LocalDate.now().plusDays(10).toString());
        assertThat(workspace.getPlan()).isEqualTo(Plan.PRO);       // 이미 낸 주기는 끝까지 쓴다
        verify(workspaces, never()).save(any());
        verify(subscriptions, never()).delete(any());
    }

    @Test
    void downgradingBetweenPaidPlans_isAlsoScheduled() {
        paidSubscription(null);
        when(contacts.countByWorkspace(WS)).thenReturn(100L);
        when(users.countByWorkspaceId(WS)).thenReturn(1L);
        when(subscriptions.setPendingPlan(WS, Plan.STANDARD)).thenReturn(true);

        assertThat(service.changePlan("STANDARD").scheduledPlan()).isEqualTo("STANDARD");
        assertThat(workspace.getPlan()).isEqualTo(Plan.PRO);
    }

    @Test
    void whenTheBillingDateHasAlreadyPassed_thereIsNoPeriodToWaitFor_soItAppliesNow() {
        workspace.setPlan(Plan.PRO);
        when(subscriptions.find(WS)).thenReturn(Optional.of(new io.github.ahrimjang.mail.core.domain.Subscription(
                WS, java.time.LocalDate.now().minusDays(2), null, 4, java.time.LocalDate.now().plusDays(3))));
        when(contacts.countByWorkspace(WS)).thenReturn(100L);
        when(users.countByWorkspaceId(WS)).thenReturn(1L);

        var result = service.changePlan("STARTER");

        assertThat(result.scheduledPlan()).isNull();
        assertThat(workspace.getPlan()).isEqualTo(Plan.STARTER);
        verify(subscriptions).delete(WS);
    }

    @Test
    void theCard_cannotBeRemovedWhileThePaidSubscriptionContinues() {
        paidSubscription(null);

        assertThatThrownBy(() -> service.removeCard())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("해지");
        assertThat(workspace.getBillingKey()).isEqualTo("bk-xyz");
    }

    @Test
    void theCard_canBeRemovedOnceCancellationIsScheduled_orWhenNothingIsBilled() {
        paidSubscription(Plan.STARTER);
        service.removeCard();
        assertThat(workspace.getBillingKey()).isNull();

        workspace.setBillingKey("bk-xyz");
        when(subscriptions.find(WS)).thenReturn(Optional.empty());
        service.removeCard();
        assertThat(workspace.getBillingKey()).isNull();
    }

    @Test
    void aScheduledChange_canBeWithdrawn() {
        service.cancelScheduledChange();

        verify(subscriptions).setPendingPlan(WS, null);
    }
}
