package io.github.ahrimjang.mail.core.service;

/** 호출 빈도 상한 초과 — API 는 429 로 돌려준다(잠시 뒤 다시 보내면 된다는 뜻). */
public class RateLimitExceededException extends RuntimeException {

    public RateLimitExceededException(String message) {
        super(message);
    }
}
