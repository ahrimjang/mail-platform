package io.github.ahrimjang.mail.common;

import java.time.Instant;

/**
 * 승인 대기함의 한 줄 — API·에이전트가 올린 캠페인 초안.
 *
 * @param campaignId 초안(DRAFT 캠페인)의 id — 작성 화면이 이 값으로 초안을 연다
 * @param title      캠페인 이름(없으면 제목)
 * @param recipients 대상 리스트의 인원
 * @param source     API | AGENT | RELEASE
 * @param keyName    올린 키의 이름
 * @param expired    기한(7일)이 지났는가 — 지나면 "다시 대기로"만 할 수 있다
 */
public record ApprovalView(Long id, Long campaignId, String title, String subject, Long listId, String listName,
                           long recipients, String source, String keyName, Instant createdAt, Instant expiresAt,
                           boolean expired) {
}
