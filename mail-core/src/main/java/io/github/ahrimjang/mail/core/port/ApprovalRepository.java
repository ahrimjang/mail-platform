package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.common.ApprovalView;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 승인 대기함 저장소 포트. */
public interface ApprovalRepository {

    Long insert(Long workspaceId, Long campaignId, Long apiKeyId, String source, String keyName, Instant expiresAt);

    /** 아직 초안으로 남아 있고 버리지 않은 것 — 최근 것부터. 발송됐거나 지워진 초안은 나오지 않는다. */
    List<ApprovalView> findOpen(Long workspaceId, Instant now);

    Optional<ApprovalView> findOpenById(Long workspaceId, Long id, Instant now);

    /** 기한이 남은 대기 건수(상단 배지). */
    long countPending(Long workspaceId, Instant now);

    /** 버림 표시 claim — 이 워크스페이스의 열린 건일 때만. */
    boolean markDiscarded(Long workspaceId, Long id, Instant now);

    /** 기한 연장("다시 대기로"). */
    boolean renew(Long workspaceId, Long id, Instant expiresAt);

    boolean notifyEmailEnabled(Long workspaceId);

    void saveNotifyEmail(Long workspaceId, boolean enabled);

    /** 알림을 받을 관리자 이메일(비활성 멤버 제외). */
    List<String> findAdminEmails(Long workspaceId);
}
