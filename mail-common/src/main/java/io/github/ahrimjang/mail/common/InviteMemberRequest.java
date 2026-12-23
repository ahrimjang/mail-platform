package io.github.ahrimjang.mail.common;

/** 멤버 초대 요청 — 이메일과 역할(ADMIN | OPERATOR). */
public record InviteMemberRequest(String email, String role) {
}
