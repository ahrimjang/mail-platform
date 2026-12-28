package io.github.ahrimjang.mail.common;

import java.util.List;

/** 승인 대기함 화면 — 목록, 대기 건수(만료 제외), 알림 메일 설정. */
public record ApprovalListView(List<ApprovalView> items, long pendingCount, boolean notifyEmail) {
}
