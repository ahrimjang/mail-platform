package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.RetentionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * 데이터 보존 — 보존 기간이 지난 참여 이벤트 원본(오픈·클릭·반송 기록)을 지운다(워커 스케줄러가 호출).
 * 디스크는 하나뿐이고 가득 차면 서비스 전체가 멈춘다. 이벤트 원본은 가장 빨리 자라는 테이블이다.
 *
 * <p>지워도 캠페인의 오픈·클릭 숫자는 남는다 — 집계는 읽기 모델({@code campaign_engagement_counts} 등)에
 * 따로 있다. 사라지는 것은 보존 기간보다 오래된 캠페인의 링크별 순위·시간대 분포·수신자별 활동 같은
 * 원본 기반 상세뿐이다.
 *
 * <p><b>삭제는 되돌릴 수 없으므로 세 단계로 켠다</b>({@code app.retention.mode}):
 * {@code off} 는 아무것도 하지 않고, {@code dry-run}(기본)은 지울 건수만 로그에 남기며,
 * {@code delete} 일 때만 실제로 지운다. 처음에는 dry-run 의 건수를 보고, 백업을 확인한 뒤 delete 로 바꾼다.
 *
 * <p>발송 메시지({@code mail_messages})는 지금은 세기만 한다 — 캠페인 상세의 수신자 목록과 발송 수 집계가
 * 이 행에 기대고 있어, 지우려면 집계 스냅샷을 먼저 고정하는 설계가 필요하다.
 */
@Service
public class DataRetentionService {

    private static final Logger log = LoggerFactory.getLogger(DataRetentionService.class);

    /** 한 번에 지우는 행 수와, 한 실행에서 도는 묶음 수의 상한(= 실행당 최대 100만 행). */
    static final int BATCH = 5_000;
    static final int MAX_BATCHES = 200;

    public enum Mode { OFF, DRY_RUN, DELETE }

    private final RetentionRepository retention;
    private final Mode mode;
    private final int eventMonths;
    private final Clock clock;

    // 생성자가 둘(운영용/테스트용 Clock 주입)이라 Spring 이 고를 쪽을 명시해야 한다
    @Autowired
    public DataRetentionService(RetentionRepository retention,
                                @Value("${app.retention.mode:dry-run}") String mode,
                                @Value("${app.retention.event-months:13}") int eventMonths) {
        this(retention, parseMode(mode), eventMonths, Clock.systemDefaultZone());
    }

    DataRetentionService(RetentionRepository retention, Mode mode, int eventMonths, Clock clock) {
        this.retention = retention;
        this.mode = mode;
        this.eventMonths = eventMonths;
        this.clock = clock;
    }

    /** 알 수 없는 값은 가장 안전한 쪽(끔)으로 읽는다 — 오타 하나로 삭제가 켜지면 안 된다. */
    static Mode parseMode(String value) {
        String v = value == null ? "" : value.trim().toLowerCase();
        return switch (v) {
            case "delete" -> Mode.DELETE;
            case "dry-run", "dryrun", "dry_run" -> Mode.DRY_RUN;
            default -> Mode.OFF;
        };
    }

    public Mode mode() {
        return mode;
    }

    /** 실행 한 번의 결과 — 로그·테스트용. */
    public record Result(Mode mode, Instant cutoff, long eligibleEvents, long deletedEvents, long oldMessages) {
    }

    /** API 키 호출 기록의 보존 기간(개월) — 구독 호출마다 한 줄씩 늘어나는 표라 따로 짧게 둔다. */
    private int apiAuditMonths = 6;

    @org.springframework.beans.factory.annotation.Value("${app.retention.api-audit-months:6}")
    public void setApiAuditMonths(int apiAuditMonths) {
        this.apiAuditMonths = apiAuditMonths;
    }

    /**
     * 보존 기간이 지난 API 키 호출 기록을 정리한다 — 이벤트 정리와 같은 모드를 따른다
     * (off 면 아무것도 안 함, dry-run 이면 세기만, delete 일 때만 지운다).
     *
     * @return 지운 건수(dry-run·off 는 0)
     */
    public long runApiAudit() {
        if (mode == Mode.OFF) {
            return 0;
        }
        int months = Math.max(1, apiAuditMonths);
        Instant cutoff = ZonedDateTime.now(clock).minusMonths(months).toInstant();
        long eligible = retention.countApiAuditBefore(cutoff);
        if (mode == Mode.DRY_RUN) {
            log.info("데이터 보존(모의 실행): {}개월보다 오래된 API 키 호출 기록 {}건이 삭제 대상입니다(삭제하지 않음).",
                    months, eligible);
            return 0;
        }
        long deleted = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            int n = retention.deleteApiAuditBefore(cutoff, BATCH);
            deleted += n;
            if (n < BATCH) {
                break;
            }
        }
        if (deleted > 0) {
            log.warn("데이터 보존: {}개월보다 오래된 API 키 호출 기록 {}건 삭제(대상 {}건)", months, deleted, eligible);
        }
        return deleted;
    }

    /** 보존 기간이 지난 이벤트를 정리한다(모드에 따라 세기만 하거나 지운다). */
    public Result run() {
        // 보존 기간은 최소 1개월 — 0 이나 음수 설정으로 최근 데이터가 지워지지 않게 한다
        int months = Math.max(1, eventMonths);
        Instant cutoff = ZonedDateTime.now(clock).minusMonths(months).toInstant();
        if (mode == Mode.OFF) {
            return new Result(mode, cutoff, 0, 0, 0);
        }
        long eligible = retention.countEventsBefore(cutoff);
        long oldMessages = retention.countMessagesBefore(cutoff);
        if (mode == Mode.DRY_RUN) {
            log.info("데이터 보존(모의 실행): {}개월보다 오래된 이벤트 {}건이 삭제 대상입니다(삭제하지 않음). "
                    + "같은 기간의 발송 메시지 {}건은 보존합니다. 실제 삭제는 APP_RETENTION_MODE=delete",
                    months, eligible, oldMessages);
            return new Result(mode, cutoff, eligible, 0, oldMessages);
        }
        long deleted = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            int n = retention.deleteEventsBefore(cutoff, BATCH);
            deleted += n;
            if (n < BATCH) {
                break;   // 남은 것이 없다
            }
        }
        if (eligible > 0 || deleted > 0) {
            log.warn("데이터 보존: {}개월보다 오래된 이벤트 {}건 삭제(대상 {}건{}). 발송 메시지 {}건은 보존",
                    months, deleted, eligible, deleted < eligible ? " — 나머지는 다음 실행에서" : "", oldMessages);
        }
        return new Result(mode, cutoff, eligible, deleted, oldMessages);
    }
}
