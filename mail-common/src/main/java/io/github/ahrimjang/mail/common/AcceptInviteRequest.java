package io.github.ahrimjang.mail.common;

/** 초대 수락 — 링크의 토큰과 본인이 정하는 비밀번호·표시 이름. */
public record AcceptInviteRequest(String token, String password, String displayName) {
}
