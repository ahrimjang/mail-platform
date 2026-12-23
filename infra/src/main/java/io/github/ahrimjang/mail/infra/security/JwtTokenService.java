package io.github.ahrimjang.mail.infra.security;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.TokenService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

/**
 * Adapter: implements the {@link TokenService} port using signed JWTs (jjwt 0.12.x).
 */
@Component
public class JwtTokenService implements TokenService {

    /** 세션을 연 수단(LoginMethod)을 담는 클레임 이름. */
    private static final String LOGIN_METHOD_CLAIM = "lm";

    private final SecretKey key;
    private final long expirationMinutes;

    public JwtTokenService(
            @Value("${app.jwt.secret:change-me-in-prod-please-use-a-long-random-secret-key-0123456789}") String secret,
            @Value("${app.jwt.expiration-minutes:120}") long expirationMinutes) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMinutes = expirationMinutes;
    }

    @Override
    public String issue(User user, String loginMethod) {
        Date now = Date.from(Instant.now());
        Date expiration = Date.from(Instant.now().plusSeconds(expirationMinutes * 60));
        return Jwts.builder()
                .subject(user.getEmail())
                .claim(LOGIN_METHOD_CLAIM, loginMethod)
                .issuedAt(now)
                .expiration(expiration)
                .signWith(key)
                .compact();
    }

    @Override
    public Optional<Session> verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (claims.getSubject() == null) {
                return Optional.empty();
            }
            // 이 표기가 생기기 전에 발급된 토큰에는 값이 없다 — null 로 둔다
            return Optional.of(new Session(claims.getSubject(), claims.get(LOGIN_METHOD_CLAIM, String.class)));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
