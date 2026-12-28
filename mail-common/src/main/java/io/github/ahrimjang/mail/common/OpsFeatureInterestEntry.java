package io.github.ahrimjang.mail.common;

import java.time.Instant;

/** 플랫폼 운영자 화면의 기능 알림 신청 한 줄. */
public record OpsFeatureInterestEntry(String feature, String email, String note, String ref, Instant createdAt) {
}
