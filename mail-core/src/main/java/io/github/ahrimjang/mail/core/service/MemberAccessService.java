package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.MemberAccessRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Set;

/**
 * 비활성화된 계정의 차단 목록. 인증 필터가 요청마다 묻기 때문에 DB 를 매번 읽지 않고 메모리에 둔다.
 *
 * <p>비활성화·재활성화는 이 인스턴스의 목록에 즉시 반영된다(그 계정의 다음 요청부터 401).
 * 다른 프로세스가 바꾼 내용은 {@link #REFRESH} 마다 DB 에서 다시 읽어 따라잡는다 — api 가 여러 대가
 * 되면 그만큼의 지연이 생긴다. DB 를 읽지 못하면 마지막으로 아는 목록을 그대로 쓴다.
 */
@Service
public class MemberAccessService {

    private static final Logger log = LoggerFactory.getLogger(MemberAccessService.class);
    static final Duration REFRESH = Duration.ofSeconds(30);

    private final MemberAccessRepository repository;
    private volatile Set<String> deactivated = Set.of();
    private volatile long loadedAtMillis = 0;

    public MemberAccessService(MemberAccessRepository repository) {
        this.repository = repository;
    }

    /** 이 이메일의 계정이 비활성화돼 있는가. */
    public boolean isDeactivated(String email) {
        if (email == null) {
            return false;
        }
        if (System.currentTimeMillis() - loadedAtMillis > REFRESH.toMillis()) {
            reload();
        }
        return deactivated.contains(User.normalizeEmail(email));
    }

    /** 비활성화·재활성화 직후 — 이 인스턴스의 목록을 바로 다시 읽는다. */
    public void reload() {
        try {
            deactivated = Set.copyOf(repository.deactivatedEmails());
            loadedAtMillis = System.currentTimeMillis();
        } catch (Exception e) {
            // 읽지 못해도 인증 전체를 멈추지는 않는다 — 아는 목록으로 계속 막고, 곧 다시 시도한다
            log.error("비활성 계정 목록을 읽지 못했다", e);
            loadedAtMillis = System.currentTimeMillis() - REFRESH.toMillis() + 5_000;
        }
    }
}
