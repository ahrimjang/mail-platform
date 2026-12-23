package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.PasswordHasher;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.NoSuchElementException;

/**
 * 로그인 상태에서의 비밀번호 변경 — 현재 비밀번호를 확인한 뒤 새 비밀번호로 바꾼다.
 *
 * <p>현재 비밀번호 확인은 로그인과 같은 추측 통로라, 로그인과 같은 잠금({@link LoginAttemptGuard})을
 * 같은 계정·IP 축으로 건다. 이미 발급된 다른 기기의 토큰은 그대로 유효하다(만료 때 끊긴다) —
 * 화면이 그렇게 안내한다.
 */
@Service
public class PasswordChangeService {

    private static final Logger log = LoggerFactory.getLogger(PasswordChangeService.class);
    static final int MIN_LENGTH = 8;
    static final int MAX_LENGTH = 200;

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final LoginAttemptGuard attempts;
    private final WorkspaceContext ctx;

    public PasswordChangeService(UserRepository users, PasswordHasher hasher, LoginAttemptGuard attempts,
                                 WorkspaceContext ctx) {
        this.users = users;
        this.hasher = hasher;
        this.attempts = attempts;
        this.ctx = ctx;
    }

    /** 이 계정에 비밀번호가 있는가 — 구글 로그인으로만 쓰는 계정은 없다(화면이 메뉴를 숨긴다). */
    public boolean hasPassword() {
        return currentUser().getPasswordHash() != null;
    }

    public void change(String currentPassword, String newPassword, String clientIp) {
        User user = currentUser();
        String email = user.getEmail();
        attempts.checkAllowed(email, clientIp);
        if (user.getPasswordHash() == null) {
            throw new IllegalStateException("구글 로그인으로 쓰는 계정에는 비밀번호가 없어요.");
        }
        if (currentPassword == null || !hasher.matches(currentPassword, user.getPasswordHash())) {
            attempts.onFailure(email, clientIp);
            throw new IllegalArgumentException("현재 비밀번호가 올바르지 않아요.");
        }
        if (newPassword == null || newPassword.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("새 비밀번호는 " + MIN_LENGTH + "자 이상이어야 합니다.");
        }
        if (newPassword.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("새 비밀번호가 너무 깁니다.");
        }
        if (newPassword.equals(currentPassword)) {
            throw new IllegalArgumentException("새 비밀번호가 현재 비밀번호와 같아요.");
        }
        user.setPasswordHash(hasher.hash(newPassword));
        users.save(user);
        attempts.onSuccess(email);
        log.info("비밀번호 변경 완료: user={}", user.getId());
    }

    private User currentUser() {
        return users.findByEmail(User.normalizeEmail(ctx.currentUserEmail()))
                .orElseThrow(() -> new NoSuchElementException("계정을 찾을 수 없습니다."));
    }
}
