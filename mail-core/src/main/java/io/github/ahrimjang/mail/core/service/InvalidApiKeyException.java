package io.github.ahrimjang.mail.core.service;

/** 공개 구독 API 의 키 인증 실패 — 컨트롤러가 401 로 매핑한다. */
public class InvalidApiKeyException extends RuntimeException {

    public InvalidApiKeyException() {
        super("유효하지 않은 API 키입니다.");
    }

    /** 키는 맞지만 받아들일 수 없는 이유가 있을 때(권한 범위 등) — 사유를 그대로 돌려준다. */
    public InvalidApiKeyException(String reason) {
        super(reason);
    }
}
