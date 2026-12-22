package io.github.ahrimjang.mail.worker;

import io.github.ahrimjang.mail.core.service.BillingRenewalService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 월 자동 갱신 청구의 박자 담당 — 로직과 이중 청구 방지는 전부
 * {@link BillingRenewalService} 에 있다.
 *
 * <p><b>기본은 꺼져 있다</b>({@code APP_BILLING_RENEWAL_ENABLED=true} 로 켠다). 실제 카드
 * 청구가 나가는 기능이라 배포만으로 켜지지 않게 한다. 꺼져 있는 동안에도 구독 주기는
 * 기록되고, 켜는 순간 밀린 갱신은 한 번만 청구된 뒤 그날부터 새 주기가 시작된다.
 * 스위치가 막는 것은 청구뿐이다 — 결제일이 된 해지·하향 예약의 적용은 항상 돈다.
 *
 * <p>업무 시간에 매시 한 번(기본 09~18시 5분). 새벽에 결제·거절 알림이 가지 않게 하고,
 * 통신 장애로 보류된 청구가 그날 안에 다시 시도되게 한다. 부팅 시에는 돌리지 않는다 —
 * 배포 시각에 청구가 나가면 안 된다.
 */
@Component
public class BillingRenewalScheduler {

    private static final Logger log = LoggerFactory.getLogger(BillingRenewalScheduler.class);

    private final BillingRenewalService renewals;
    private final boolean enabled;

    public BillingRenewalScheduler(BillingRenewalService renewals,
                                   @Value("${app.billing.renewal-enabled:false}") boolean enabled) {
        this.renewals = renewals;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void announce() {
        log.info("월 자동 갱신 청구: {}", enabled ? "켜짐" : "꺼짐 (APP_BILLING_RENEWAL_ENABLED=true 로 켠다)");
    }

    @Scheduled(cron = "${app.billing.renewal-cron:0 5 9-18 * * *}")
    public void renew() {
        // 해지·하향 예약 적용은 청구 스위치와 무관하다 — 청구가 꺼져 있어도 해지는 적용돼야 한다
        renewals.applyDuePlanChanges();
        if (!enabled) {
            return;
        }
        renewals.renewDue();
    }
}
