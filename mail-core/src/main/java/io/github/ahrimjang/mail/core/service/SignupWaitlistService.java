package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.WaitlistRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 가입 정원이 찼을 때의 대기 신청. 정원 판정은 가입({@code AuthService})과 같은 기준
 * ({@code app.beta.signup-cap}, 워크스페이스 수)을 쓴다 — 가입 화면이 "지금 가입할 수 있는가"를
 * 먼저 물어 폼을 고르기 위한 공개 조회와, 이메일 하나를 남기는 신청 두 가지다.
 *
 * <p>로그인 없이 열린 경로라 물량을 스스로 묶는다: 주소 형식·일회용 도메인을 거르고,
 * 명단이 {@value #MAX_ENTRIES}건을 넘으면 더 받지 않는다(운영자가 처리하지 못할 양을
 * 쌓아 두는 것은 의미가 없다). 안내 메일은 자동으로 보내지 않는다.
 */
@Service
public class SignupWaitlistService {

    private static final Logger log = LoggerFactory.getLogger(SignupWaitlistService.class);
    static final int MAX_ENTRIES = 5_000;

    private final WaitlistRepository waitlist;
    private final WorkspaceRepository workspaces;
    private final int betaSignupCap;

    public SignupWaitlistService(WaitlistRepository waitlist, WorkspaceRepository workspaces,
                                 @Value("${app.beta.signup-cap:0}") int betaSignupCap) {
        this.waitlist = waitlist;
        this.workspaces = workspaces;
        this.betaSignupCap = betaSignupCap;
    }

    /** 지금 새 워크스페이스를 만들 수 있는가(정원 0 = 무제한). */
    public boolean isSignupOpen() {
        return betaSignupCap <= 0 || workspaces.count() < betaSignupCap;
    }

    /**
     * 대기 신청을 남긴다. 같은 주소가 다시 와도 오류가 아니다 — 한 건으로 남고 응답도 같다
     * (누가 이미 신청했는지 응답으로 알 수 없게).
     */
    public void join(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new IllegalArgumentException("이메일 주소를 입력해주세요.");
        }
        String email = User.normalizeEmail(rawEmail);
        if (email.length() > 320 || !EmailAddressValidator.isSendable(email)) {
            throw new IllegalArgumentException("이메일 주소를 다시 확인해주세요.");
        }
        if (DisposableEmailDomains.isDisposable(email)) {
            throw new IllegalArgumentException("일회용 이메일 주소로는 신청할 수 없어요.");
        }
        if (isSignupOpen()) {
            throw new IllegalStateException("지금은 바로 가입할 수 있어요. 가입 화면에서 계정을 만들어주세요.");
        }
        if (waitlist.count() >= MAX_ENTRIES) {
            throw new IllegalStateException("대기 신청이 많아 지금은 더 받지 못하고 있어요. 나중에 다시 시도해주세요.");
        }
        if (waitlist.add(email)) {
            log.info("가입 대기 신청 접수 (누적 {}건)", waitlist.count());
        }
    }
}
