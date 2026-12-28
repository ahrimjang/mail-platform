package io.github.ahrimjang.mail.api.auth;

import io.github.ahrimjang.mail.core.service.ApiKeyService;
import io.github.ahrimjang.mail.core.service.ApiRateLimiter;
import io.github.ahrimjang.mail.core.service.InvalidApiKeyException;
import io.github.ahrimjang.mail.core.service.RateLimitExceededException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 공개 API({@code /api/public/v1/**})의 키 인증 — {@code Authorization: Bearer <API 키>}.
 *
 * <p>키가 맞으면 그 키를 요청의 주체로 세운다({@link SecurityWorkspaceContext} 가 워크스페이스를 키에서 읽는다).
 * 키로는 관리자·운영자 권한을 얻지 못한다. 권한 범위는 각 엔드포인트가 따로 확인한다.
 * 다른 경로는 건드리지 않는다.
 */
@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    static final String PREFIX = "/api/public/v1/";

    private final ApiKeyService apiKeys;
    private final ApiRateLimiter rateLimiter;

    public ApiKeyAuthFilter(ApiKeyService apiKeys, ApiRateLimiter rateLimiter) {
        this.apiKeys = apiKeys;
        this.rateLimiter = rateLimiter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        String rawKey = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
        try {
            ApiKeyService.Principal principal = apiKeys.authenticateAny(rawKey);
            rateLimiter.acquireCall(principal.keyId());
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        } catch (InvalidApiKeyException e) {
            write(response, HttpServletResponse.SC_UNAUTHORIZED, e.getMessage());
            return;
        } catch (RateLimitExceededException e) {
            write(response, 429, e.getMessage());
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static void write(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        String safe = message == null ? "" : message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getOutputStream().write(("{\"error\":\"" + safe + "\"}").getBytes(StandardCharsets.UTF_8));
    }
}
