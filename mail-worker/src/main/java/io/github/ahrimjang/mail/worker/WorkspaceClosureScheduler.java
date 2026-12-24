package io.github.ahrimjang.mail.worker;

import io.github.ahrimjang.mail.core.service.WorkspaceClosureService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 유예가 끝난 워크스페이스를 하루 한 번 로그로 보고한다 — 판단은 {@link WorkspaceClosureService} 에 있다.
 * 이 작업은 데이터를 지우지 않는다(파기 작업은 보존 범위가 정해진 뒤에 붙인다).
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
        log.info("탈퇴 삭제 대상 보고: {} (APP_CLOSURE_PURGE_MODE = off | dry-run | delete — 어떤 값이어도 지금은 지우지 않는다)",
                closures.purgeMode());
    }

    @Scheduled(cron = "${app.closure.cron:0 0 5 * * *}")
    public void run() {
        int due = closures.reportDue();
        if (due > 0) {
            log.info("탈퇴 삭제 대상 {}건 — 운영자 확인 필요", due);
        }
    }
}
