package io.github.ahrimjang.mail.common;

/** 지금 새로 가입할 수 있는가 — false 면 가입 화면이 대기 신청 폼으로 바뀐다. */
public record SignupStatusView(boolean open) {
}
