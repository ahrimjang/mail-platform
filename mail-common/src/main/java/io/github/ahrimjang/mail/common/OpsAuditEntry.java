package io.github.ahrimjang.mail.common;

import java.time.Instant;

/** 플랫폼 운영자 감사 로그 한 줄 — 누가·언제·어느 테넌트/캠페인에·무엇을. */
public record OpsAuditEntry(
        Long id,
        String actorEmail,
        /** 조치 당시 세션의 로그인 수단 — PASSWORD | GOOGLE, 기록이 없으면 null. */
        String loginMethod,
        String action,
        Long workspaceId,
        Long campaignId,
        String detail,
        Instant createdAt
) {
}
