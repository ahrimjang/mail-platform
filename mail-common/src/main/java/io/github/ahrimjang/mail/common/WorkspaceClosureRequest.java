package io.github.ahrimjang.mail.common;

/** 탈퇴 신청 — 실수 방지를 위해 워크스페이스 이름을 그대로 입력받는다. */
public record WorkspaceClosureRequest(String confirmName) {
}
