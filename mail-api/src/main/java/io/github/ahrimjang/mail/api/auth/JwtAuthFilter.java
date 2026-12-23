package io.github.ahrimjang.mail.api.auth;

import io.github.ahrimjang.mail.core.port.TokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Reads a Bearer token from the Authorization header and, if valid, populates the
 * security context with the authenticated user email.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final TokenService tokens;
    private final io.github.ahrimjang.mail.core.service.MemberAccessService memberAccess;

    public JwtAuthFilter(TokenService tokens,
                         io.github.ahrimjang.mail.core.service.MemberAccessService memberAccess) {
        this.tokens = tokens;
        this.memberAccess = memberAccess;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            // 비활성화된 멤버의 토큰은 유효 기간이 남아 있어도 인증으로 치지 않는다(→ 401)
            tokens.verify(token).filter(session -> !memberAccess.isDeactivated(session.email()))
                    .ifPresent(session -> {
                        var auth = new UsernamePasswordAuthenticationToken(session.email(), null, List.of());
                        // 세션을 연 수단 — SecurityWorkspaceContext.loginMethod() 가 꺼내 쓴다
                        auth.setDetails(session.loginMethod());
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    });
        }
        chain.doFilter(request, response);
    }
}
