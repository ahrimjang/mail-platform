package io.github.ahrimjang.mail.core.port;

import java.time.LocalDate;
import java.util.List;

/** 포트: 공개 도구의 날짜별 사용 횟수. */
public interface ToolUsageRepository {

    record Row(String tool, LocalDate day, long uses) {
    }

    /** 그 날의 횟수를 1 올린다(없으면 만든다) — 한 문장으로 원자적으로. */
    void increment(String tool, LocalDate day);

    /** since 이후의 횟수 — 최근 날짜부터. */
    List<Row> findSince(LocalDate since);
}
