package io.github.ahrimjang.mail.common;

/** 유료 요금제가 열려 있는지 — 요금제·관리 화면이 결제 버튼과 알림 신청 버튼 중 하나를 고른다. */
public record PaidPlansStatusView(boolean open) {
}
