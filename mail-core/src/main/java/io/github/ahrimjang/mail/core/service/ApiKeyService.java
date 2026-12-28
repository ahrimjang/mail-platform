package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.ApiKeyListView;
import io.github.ahrimjang.mail.common.ApiKeyView;
import io.github.ahrimjang.mail.common.IssuedApiKeyView;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.ApiKeyRepository;
import io.github.ahrimjang.mail.core.port.ApiKeyRepository.ApiKey;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * API 키 — 워크스페이스가 자기 서비스나 에이전트에 주는 키. 키마다 이름과 권한 범위가 있고,
 * 키 전체는 발급할 때 한 번만 보여 준다(저장은 해시와 앞부분만).
 *
 * <p>권한 범위: {@code subscribe}(구독자 추가) · {@code read}(조회) · {@code draft}(초안·테스트 발송) ·
 * {@code send}(발송 — {@code app.api.send-scope-enabled} 가 꺼져 있으면 발급할 수 없다).
 * 새 키의 기본 범위는 {@code subscribe} 하나다.
 */
@Service
public class ApiKeyService {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyService.class);

    public static final String SUBSCRIBE = "subscribe";
    public static final String READ = "read";
    public static final String DRAFT = "draft";
    public static final String SEND = "send";
    /** 저장·표시 순서. */
    static final List<String> ALL_SCOPES = List.of(SUBSCRIBE, READ, DRAFT, SEND);
    static final int MAX_KEYS = 5;
    static final int PREFIX_LENGTH = 12;
    private static final int MAX_NAME = 100;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ApiKeyRepository keys;
    private final UserRepository users;
    private final WorkspaceContext ctx;
    private final boolean sendScopeEnabled;

    public ApiKeyService(ApiKeyRepository keys, UserRepository users, WorkspaceContext ctx,
                         @Value("${app.api.send-scope-enabled:false}") boolean sendScopeEnabled) {
        this.keys = keys;
        this.users = users;
        this.ctx = ctx;
        this.sendScopeEnabled = sendScopeEnabled;
    }

    /** 키를 누구의 어떤 권한으로 받아들였는지 — 공개 경로가 워크스페이스를 여기서 얻는다. */
    public record Principal(Long keyId, Long workspaceId, String keyName, List<String> scopes, Long ownerUserId) {
    }

    // ── 검증 (공개 경로) ───────────────────────────────────────────────────

    /**
     * 키를 확인하고 필요한 권한이 있는지 본다. 키가 없거나 틀리거나 폐기됐으면, 또는 권한이 없으면
     * {@link InvalidApiKeyException}(401) — 권한이 없을 때는 사유를 메시지에 담는다.
     */
    public Principal authenticate(String rawKey, String requiredScope) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new InvalidApiKeyException();
        }
        ApiKey key = keys.findActiveByHash(hash(rawKey.trim())).orElseThrow(InvalidApiKeyException::new);
        if (!key.has(requiredScope)) {
            throw new InvalidApiKeyException("이 API 키에는 '" + requiredScope + "' 권한이 없습니다. 관리 화면에서 권한이 있는 키를 발급해 주세요.");
        }
        // send 권한은 플랫폼 설정이 꺼지면 이미 발급된 키에서도 통하지 않는다
        if (SEND.equals(requiredScope) && !sendScopeEnabled) {
            throw new InvalidApiKeyException("발송 권한은 지금 사용할 수 없습니다.");
        }
        keys.touchLastUsed(key.id(), Instant.now());
        return new Principal(key.id(), key.workspaceId(), key.name(), key.scopeList(), key.ownerUserId());
    }

    /**
     * 키만 확인한다(권한은 호출하는 쪽이 {@link #requireScope} 로 본다) — 공개 API 의 인증 필터가 쓴다.
     * 키가 없거나 틀리거나 폐기됐으면 {@link InvalidApiKeyException}.
     */
    public Principal authenticateAny(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new InvalidApiKeyException();
        }
        ApiKey key = keys.findActiveByHash(hash(rawKey.trim())).orElseThrow(InvalidApiKeyException::new);
        keys.touchLastUsed(key.id(), Instant.now());
        return new Principal(key.id(), key.workspaceId(), key.name(), key.scopeList(), key.ownerUserId());
    }

    /** 이 키에 권한 범위가 있는지 — 없으면 {@link ApiScopeDeniedException}(403). */
    public void requireScope(Principal principal, String scope) {
        if (!principal.scopes().contains(scope) || (SEND.equals(scope) && !sendScopeEnabled)) {
            throw new ApiScopeDeniedException(scope);
        }
    }

    /** 호출 기록 — 인자 원문 대신 해시를 남긴다. 기록 실패가 호출을 깨지 않게 한다. */
    public void recordCall(Principal principal, String action, String argsSource, String outcome, Long campaignId) {
        try {
            keys.audit(principal.keyId(), principal.workspaceId(), action,
                    argsSource == null ? null : hash(argsSource), outcome, campaignId);
        } catch (RuntimeException e) {
            log.warn("API 키 호출 기록 실패: key={} action={} — {}", principal.keyId(), action, e.toString());
        }
    }

    // ── 관리 (콘솔, ADMIN) ────────────────────────────────────────────────

    public ApiKeyListView list() {
        requireAdmin();
        List<ApiKeyView> views = keys.findActiveByWorkspace(ctx.currentWorkspaceId()).stream()
                .map(ApiKeyService::toView).toList();
        return new ApiKeyListView(views, MAX_KEYS, sendScopeEnabled);
    }

    public IssuedApiKeyView issue(String name, List<String> requestedScopes) {
        requireAdmin();
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("키 이름을 입력해 주세요.");
        }
        if (cleanName.length() > MAX_NAME) {
            throw new IllegalArgumentException("키 이름은 " + MAX_NAME + "자 이내로 입력해 주세요.");
        }
        List<String> scopes = normalizeScopes(requestedScopes);
        Long workspaceId = ctx.currentWorkspaceId();
        if (keys.countActive(workspaceId) >= MAX_KEYS) {
            throw new IllegalStateException("키는 " + MAX_KEYS + "개까지 만들 수 있습니다. 쓰지 않는 키를 폐기한 뒤 다시 시도해 주세요.");
        }
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String raw = "opk_" + HexFormat.of().formatHex(bytes);   // opk_ + 48 hex = 52자
        Long ownerId = users.findByEmail(User.normalizeEmail(ctx.currentUserEmail())).map(User::getId).orElse(null);
        Long id = keys.insert(workspaceId, cleanName, raw.substring(0, PREFIX_LENGTH), hash(raw),
                String.join(",", scopes), ownerId);
        log.info("API 키 발급: workspace={} key={} scopes={} by={}", workspaceId, id, scopes, ctx.currentUserEmail());
        ApiKeyView info = keys.findActiveByWorkspace(workspaceId).stream()
                .filter(k -> k.id().equals(id)).findFirst().map(ApiKeyService::toView)
                .orElseThrow(() -> new NoSuchElementException("api key not found"));
        return new IssuedApiKeyView(raw, info);
    }

    public void revoke(Long keyId) {
        requireAdmin();
        if (!keys.revoke(ctx.currentWorkspaceId(), keyId, Instant.now())) {
            throw new NoSuchElementException("api key not found: " + keyId);
        }
        log.info("API 키 폐기: workspace={} key={} by={}", ctx.currentWorkspaceId(), keyId, ctx.currentUserEmail());
    }

    private List<String> normalizeScopes(List<String> requested) {
        List<String> picked = new ArrayList<>();
        if (requested != null) {
            for (String s : requested) {
                String scope = s == null ? "" : s.trim().toLowerCase();
                if (scope.isEmpty()) {
                    continue;
                }
                if (!ALL_SCOPES.contains(scope)) {
                    throw new IllegalArgumentException("알 수 없는 권한입니다: " + s);
                }
                if (SEND.equals(scope) && !sendScopeEnabled) {
                    throw new IllegalArgumentException("발송 권한은 지금 발급할 수 없습니다.");
                }
                if (!picked.contains(scope)) {
                    picked.add(scope);
                }
            }
        }
        if (picked.isEmpty()) {
            picked.add(SUBSCRIBE);   // 기본 범위
        }
        picked.sort((a, b) -> ALL_SCOPES.indexOf(a) - ALL_SCOPES.indexOf(b));
        return picked;
    }

    private static ApiKeyView toView(ApiKey k) {
        return new ApiKeyView(k.id(), k.name(), k.prefix(), k.scopeList(), k.ownerEmail(), k.migrated(),
                k.createdAt(), k.lastUsedAt());
    }

    /** 키의 저장·조회용 해시 — sha256 16진수(옮겨 온 키의 해시를 만든 마이그레이션과 같은 방식). */
    static String hash(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void requireAdmin() {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("API 키는 관리자만 다룰 수 있어요.");
        }
    }
}
