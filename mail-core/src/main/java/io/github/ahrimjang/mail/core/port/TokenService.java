package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.core.domain.User;

import java.util.Optional;

/**
 * Token port for issuing and verifying authentication tokens. Implemented by an infra adapter.
 */
public interface TokenService {

    /**
     * 서명된 JWT 를 발급한다 — subject 는 이메일, 그리고 이 세션이 어떤 수단으로 열렸는지
     * ({@link io.github.ahrimjang.mail.core.domain.LoginMethod})를 함께 담는다.
     */
    String issue(User user, String loginMethod);

    /** 토큰을 검증해 세션 정보를 돌려준다. 유효하지 않으면 empty. */
    Optional<Session> verify(String token);

    /**
     * 검증된 토큰의 내용. 로그인 수단 표기가 없는 옛 토큰은 {@code loginMethod} 가 null 이다
     * (구글 로그인으로 보지 않는다).
     */
    record Session(String email, String loginMethod) {
    }
}
