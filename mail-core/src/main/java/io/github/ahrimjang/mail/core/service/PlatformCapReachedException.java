package io.github.ahrimjang.mail.core.service;

/** 플랫폼 전체 일 발송 상한 도달 — 테넌트 잘못이 아니므로 한도 초과(상향 안내)와 구분한다. API 는 409. */
public class PlatformCapReachedException extends IllegalStateException {

    public PlatformCapReachedException(String message) {
        super(message);
    }
}
