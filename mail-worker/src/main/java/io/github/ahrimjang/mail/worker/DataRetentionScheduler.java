package io.github.ahrimjang.mail.worker;

import io.github.ahrimjang.mail.core.service.DataRetentionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 데이터 보존 작업의 박자 담당 — 판단과 삭제는 {@link DataRetentionService} 에 있다.
 * 하루 한 번, 발송·오픈이 가장 적은 새벽에 돈다. 부팅 시에는 돌리지 않는다(배포 시각에 삭제가 돌지 않게).
 */
@Component
public class DataRetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(DataRetentionScheduler.class);

    private final DataRetentionService retention;

    public DataRetentionScheduler(DataRetentionService retention) {
        this.retention = retention;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void announce() {
        log.info("데이터 보존 작업: {} (APP_RETENTION_MODE = off | dry-run | delete)", retention.mode());
    }

    @Scheduled(cron = "${app.retention.cron:0 30 4 * * *}")
    public void run() {
        retention.run();
        retention.runApiAudit();
    }
}
