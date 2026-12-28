package io.github.ahrimjang.mail.common;

import java.time.Instant;

/** 플랫폼 운영자 화면의 유료 요금제 알림 신청 한 줄. */
public record OpsPaidInterestEntry(String email, String plan, Integer expectedMonthlySends, Long workspaceId,
                                   String source, String ref, Instant createdAt) {
}
