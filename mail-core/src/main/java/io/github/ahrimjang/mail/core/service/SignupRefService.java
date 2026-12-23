package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.SignupRefRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

/**
 * 가입 유입 경로 기록 — 공개 페이지의 {@code ?ref=…} 값을 가입 직후 워크스페이스에 남긴다.
 * 어느 글·페이지에서 가입이 생기는지 운영자 퍼널에서 보기 위한 것이고, 외부 분석 도구를 쓰지 않는다.
 *
 * <p>값은 영문·숫자·{@code -_} 32자 이내만 받는다. 그 밖의 값은 조용히 버린다(가입을 막지 않는다).
 */
@Service
public class SignupRefService {

    private static final Logger log = LoggerFactory.getLogger(SignupRefService.class);
    static final Pattern REF = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    private final SignupRefRepository refs;

    public SignupRefService(SignupRefRepository refs) {
        this.refs = refs;
    }

    /** 형식에 맞는 값이면 그대로, 아니면 null. */
    static String sanitize(String ref) {
        if (ref == null) {
            return null;
        }
        String trimmed = ref.trim();
        return REF.matcher(trimmed).matches() ? trimmed : null;
    }

    /** 가입(또는 구글 즉석 가입) 직후에 부른다. 실패해도 가입은 그대로 성공이다. */
    public void record(String email, String ref) {
        String clean = sanitize(ref);
        if (clean == null || email == null) {
            return;
        }
        try {
            refs.recordForNewWorkspace(User.normalizeEmail(email), clean);
        } catch (RuntimeException e) {
            log.warn("가입 유입 경로 기록 실패(가입은 성공): {}", e.toString());
        }
    }
}
