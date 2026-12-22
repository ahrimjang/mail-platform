package io.github.ahrimjang.mail.common;

import java.time.Instant;

/** 플랫폼 운영자 화면의 가입 대기 신청 한 줄. */
public record OpsWaitlistEntry(String email, Instant createdAt) {
}
