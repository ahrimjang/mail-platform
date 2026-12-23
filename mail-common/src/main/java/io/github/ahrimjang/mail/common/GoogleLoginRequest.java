package io.github.ahrimjang.mail.common;

/** 구글 로그인 요청 — Google Identity Services 버튼이 발급한 ID 토큰(JWT). */
public record GoogleLoginRequest(String idToken, String ref) {   // ref = 가입 유입 경로(즉석 가입일 때만 쓰인다)
    /** ref 도입 이전 시그니처 호환. */
    public GoogleLoginRequest(String idToken) {
        this(idToken, null);
    }
}
