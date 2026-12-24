package io.github.ahrimjang.mail.worker;

import io.github.ahrimjang.mail.core.service.WorkspaceClosureService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 유예가 끝난 워크스페이스를 하루 한 번 처리한다 — 판단과 파기는 {@link WorkspaceClosureService} 에 있다.
 * 기본(dry-run)은 대상을 로그로 보고만 한다. 실제 파기는 APP_CLOSURE_PURGE_MODE=delete 일 때만(되돌릴 수 없다).
 * 부팅 시에는 돌리지 않는다(배포 시각에 삭제가 돌지 않게).
 */
@Component
public class WorkspaceClosureScheduler {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceClosureScheduler.class);

    private final WorkspaceClosureService closures;

    public WorkspaceClosureScheduler(WorkspaceClosureService closures) {
        this.closures = closures;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void announce() {
        log.info("탈퇴 워크스페이스 처리: {} (APP_CLOSURE_PURGE_MODE = off | dry-run | delete)",
                closures.purgeMode());
    }

    @Scheduled(cron = "${app.closure.cron:0 0 5 * * *}")
    public void run() {
        int due = closures.reportDue();
        if (due > 0) {
            log.info("탈퇴 삭제 대상 {}건 처리({})", due, closures.purgeMode());
        }
    }
}
