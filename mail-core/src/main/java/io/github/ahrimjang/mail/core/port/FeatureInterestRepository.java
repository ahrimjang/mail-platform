package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;

/** 포트: 준비 여부를 살펴보는 기능의 알림 신청 명단. */
public interface FeatureInterestRepository {

    record Entry(String feature, String email, String note, String ref, Instant createdAt) {
    }

    /** 신청을 남긴다. 그 기능에 이미 있는 주소면 아무것도 바꾸지 않고 false. */
    boolean add(Entry entry);

    long count();

    /** 최근 신청부터. */
    List<Entry> findRecent(int limit);
}
