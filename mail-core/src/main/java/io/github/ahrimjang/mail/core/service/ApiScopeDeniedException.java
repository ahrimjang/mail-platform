package io.github.ahrimjang.mail.core.service;

/** 키는 유효하지만 이 작업의 권한 범위가 없다 — 공개 API 가 403 으로 답한다. */
public class ApiScopeDeniedException extends RuntimeException {

    public ApiScopeDeniedException(String scope) {
        super("이 API 키에는 '" + scope + "' 권한이 없습니다. 관리 화면에서 권한이 있는 키를 발급해 주세요.");
    }
}
