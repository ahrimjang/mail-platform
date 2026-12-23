package io.github.ahrimjang.mail.common;

/** 로그인 상태에서의 비밀번호 변경 요청 — 현재 비밀번호 확인 후 새 비밀번호로. */
public record PasswordChangeRequest(String currentPassword, String newPassword) {
}
