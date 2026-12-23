package io.github.ahrimjang.mail.common;

import java.time.Instant;

/** 대기 중인 초대 한 줄(관리 화면)이자, 초대 수락 화면이 보여 주는 내용. */
public record InviteView(Long id, String email, String role, String workspaceName,
                         String invitedBy, Instant createdAt, Instant expiresAt) {
}
