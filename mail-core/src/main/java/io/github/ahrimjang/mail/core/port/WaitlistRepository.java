package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;

/** 가입 대기 신청 저장소 포트. */
public interface WaitlistRepository {

    /** 신청을 남긴다. 이미 있는 주소면 아무 일도 하지 않고 false. */
    boolean add(String email);

    long count();

    /** 신청순(먼저 온 사람이 위). */
    List<Entry> findAll(int limit);

    record Entry(String email, Instant createdAt) {
    }
}
