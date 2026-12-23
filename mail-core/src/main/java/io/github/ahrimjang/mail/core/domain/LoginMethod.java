package io.github.ahrimjang.mail.core.domain;

/**
 * 세션이 열린 수단 — 토큰에 담겨 요청마다 따라온다. 운영 콘솔(/ops)의 접근 조건과
 * 감사 로그가 이 값을 본다.
 */
public final class LoginMethod {

    /** 이메일 + 비밀번호(가입 직후·초대 수락 직후의 세션 포함). */
    public static final String PASSWORD = "PASSWORD";
    /** 구글 로그인 — 구글 계정의 보호 수준(2단계 인증 등)을 그대로 물려받는다. */
    public static final String GOOGLE = "GOOGLE";

    private LoginMethod() {
    }
}
