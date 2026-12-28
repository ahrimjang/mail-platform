package io.github.ahrimjang.mail.core.service;

/** 유료 요금제가 아직 열리지 않아 받을 수 없는 요청(409). */
public class PaidPlansClosedException extends IllegalStateException {
    public PaidPlansClosedException() {
        super("유료 요금제는 아직 열리지 않았어요. 열리면 알려 드릴게요 — 요금제 화면에서 알림을 신청해 주세요.");
    }
}
