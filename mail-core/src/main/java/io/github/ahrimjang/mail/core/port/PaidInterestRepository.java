package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;

/** 포트: 유료 요금제 공개 전 알림 신청 명단. */
public interface PaidInterestRepository {

    record Entry(String email, String plan, Integer expectedMonthlySends, Long workspaceId,
                 String source, String ref, Instant createdAt) {
    }

    /** 신청을 남긴다. 이미 있는 주소면 아무것도 바꾸지 않고 false. */
    boolean add(Entry entry);

    long count();

    /** 최근 신청부터. */
    List<Entry> findRecent(int limit);
}
