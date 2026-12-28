package io.github.ahrimjang.mail.core.port;

import java.time.Instant;

/** 보존 기간이 지난 데이터의 집계와 삭제 — 워커의 보존 작업만 쓴다. */
public interface RetentionRepository {

    /** {@code before} 보다 오래된 참여 이벤트(오픈·클릭·반송 원본) 수. */
    long countEventsBefore(Instant before);

    /** 가장 오래된 것부터 최대 {@code batch}건을 지우고 지운 수를 돌려준다. */
    int deleteEventsBefore(Instant before, int batch);

    /** {@code before} 보다 오래된 발송 메시지 수 — 지금은 세기만 한다(삭제 대상 아님). */
    long countMessagesBefore(Instant before);

    /** {@code before} 보다 오래된 API 키 호출 기록 수. */
    default long countApiAuditBefore(Instant before) {
        return 0;
    }

    /** 가장 오래된 것부터 최대 {@code batch}건의 API 키 호출 기록을 지우고 지운 수를 돌려준다. */
    default int deleteApiAuditBefore(Instant before, int batch) {
        return 0;
    }
}
