package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.AuthResponse;
import io.github.ahrimjang.mail.common.LoginRequest;
import io.github.ahrimjang.mail.common.SignupRequest;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.PasswordHasher;
import io.github.ahrimjang.mail.core.port.TokenService;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.springframework.stereotype.Service;

/**
 * Use cases for registering and authenticating users.
 *
 * <p>Signup registers a company: it creates the tenant workspace and its
 * first user as ADMIN (further members are added from the admin console).
 * Login verifies the supplied password against the stored hash. Both paths
 * return an {@link AuthResponse} carrying a freshly minted JWT plus the
 * workspace/role the console needs.
 */
@Service
public class AuthService {

    private final UserRepository users;
    private final WorkspaceRepository workspaces;
    private final PasswordHasher hasher;
    private final TokenService tokens;
    private final LoginAttemptGuard attempts;
    private final EmailVerificationService verification;
    private final io.github.ahrimjang.mail.core.port.GoogleIdentityVerifier google;
    private final MemberAccessService memberAccess;
    private final int betaSignupCap;   // 0 = 무제한 (베타 정원 — 환경변수로만 조절)

    public AuthService(UserRepository users, WorkspaceRepository workspaces,
                       PasswordHasher hasher, TokenService tokens, LoginAttemptGuard attempts,
                       EmailVerificationService verification,
                       io.github.ahrimjang.mail.core.port.GoogleIdentityVerifier google,
                       @org.springframework.beans.factory.annotation.Value("${app.beta.signup-cap:0}") int betaSignupCap,
                       MemberAccessService memberAccess) {
        this.memberAccess = memberAccess;
        this.users = users;
        this.workspaces = workspaces;
        this.hasher = hasher;
        this.tokens = tokens;
        this.attempts = attempts;
        this.verification = verification;
        this.google = google;
        this.betaSignupCap = betaSignupCap;
    }

    /**
     * 베타 가입 정원 — 워크스페이스 수가 정원에 닿으면 신규 가입(=워크스페이스 생성)을
     * 막는다. 초기 SES 평판 워밍업 기간의 발송량 통제 장치이기도 하다. 기존 계정
     * 로그인·멤버 추가는 영향 없고, 해제는 배포 없이 환경변수 제거로 끝난다.
     */
    private void assertActive(User user) {
        if (memberAccess.isDeactivated(user.getEmail())) {
            throw new IllegalStateException("비활성화된 계정이에요. 워크스페이스 관리자에게 문의해주세요.");
        }
    }

    private void assertBetaCapacity() {
        if (betaSignupCap > 0 && workspaces.count() >= betaSignupCap) {
            throw new IllegalStateException(
                    "지금은 베타 기간이라 가입 정원이 가득 찼어요. 자리가 나는 대로 순서대로 열어드릴게요 — 조금만 기다려주세요.");
        }
    }

    public AuthResponse signup(SignupRequest r) {
        if (r.email() == null || r.email().isBlank()
                || r.password() == null || r.password().isBlank()) {
            throw new IllegalArgumentException("email and password are required");
        }
        // 대소문자·공백을 여기서 한 번 털어낸다 — 중복 검사와 저장이 다른 철자를 보면
        // User@x.com 과 user@x.com 이 각각 가입되고, 둘 중 하나로는 로그인이 안 된다.
        String email = User.normalizeEmail(r.email());
        // 일회용 주소로 무료 발송량을 양산하는 계정 farming 차단 — 평판 방어의 입구
        if (DisposableEmailDomains.isDisposable(email)) {
            throw new IllegalArgumentException("일회용 이메일 주소로는 가입할 수 없어요. 실제 사용하는 주소를 입력해주세요.");
        }
        if (users.existsByEmail(email)) {
            throw new IllegalStateException("email already registered: " + email);
        }
        assertBetaCapacity();

        // A signup registers the company: the workspace is the tenant boundary,
        // and its first account runs it as ADMIN.
        String companyName = r.companyName() == null || r.companyName().isBlank()
                ? email.split("@")[0] + " 워크스페이스"
                : r.companyName().trim();
        Workspace workspace = workspaces.save(Workspace.of(companyName));

        String passwordHash = hasher.hash(r.password());
        User user = User.register(email, passwordHash, r.displayName());
        user.setWorkspaceId(workspace.getId());
        user.setRole("ADMIN");
        User saved = users.save(user);
        String token = tokens.issue(saved, io.github.ahrimjang.mail.core.domain.LoginMethod.PASSWORD);

        // 소유 검증 메일 — 발송 실패해도 가입은 성공(콘솔 배너의 재발송이 복구 경로)
        verification.send(saved);

        return new AuthResponse(token, saved.getEmail(), r.displayName(), workspace.getName(),
                saved.getRole(), false);
    }

    /**
     * @param clientIp 브루트포스 잠금의 IP 축 키 (프록시 뒤에서는 X-Forwarded-For 해석값)
     */
    public AuthResponse login(LoginRequest r, String clientIp) {
        // 정규화를 맨 앞에서 한 번 — 조회뿐 아니라 잠금 키도 여기서 갈린다. 원본을 키로 쓰면
        // 대소문자만 바꿔가며(user@x / User@x / uSer@x …) 계정 축 잠금을 무한히 우회할 수 있다.
        String email = User.normalizeEmail(r.email());
        // 잠긴 계정/IP 는 비밀번호 검증(BCrypt 비용)까지 가지 않고 여기서 끊는다
        attempts.checkAllowed(email, clientIp);
        User user = users.findByEmail(email).orElse(null);
        // 소셜 가입 계정은 비밀번호가 없다 — BCrypt 비교 전에 끊되, 실패 카운트는 함께
        // 올리고 문구도 일반 실패와 같게 한다. 다른 문구를 주면 "이 주소가 가입돼 있고
        // 소셜 계정이다"를 무제한으로 물어보는 계정 열거 오라클이 된다.
        if (user != null && user.getPasswordHash() == null) {
            attempts.onFailure(email, clientIp);
            throw new IllegalArgumentException("이메일 또는 비밀번호가 올바르지 않아요.");
        }
        if (user == null || !hasher.matches(r.password(), user.getPasswordHash())) {
            attempts.onFailure(email, clientIp);
            throw new IllegalArgumentException("invalid email or password");
        }
        attempts.onSuccess(email);
        // 비활성화된 멤버 — 비밀번호가 맞은 뒤에만 알려 준다(틀린 시도에는 계정 상태를 드러내지 않는다)
        assertActive(user);
        String workspaceName = workspaces.findById(user.getWorkspaceId())
                .map(Workspace::getName)
                .orElse(null);
        return new AuthResponse(tokens.issue(user, io.github.ahrimjang.mail.core.domain.LoginMethod.PASSWORD), user.getEmail(), user.getDisplayName(),
                workspaceName, user.getRole(), user.isEmailVerified());
    }

    /**
     * 구글 로그인 — ID 토큰 검증 후 계정이 없으면 즉석 가입(워크스페이스 생성),
     * 있으면 연결 로그인. 구글이 메일함 소유를 이미 검증했으므로(email_verified)
     * 우리 인증 메일 절차를 건너뛰고 발송 게이트도 바로 열린다. 비밀번호 브루트포스
     * 잠금({@link LoginAttemptGuard})은 비밀번호 추측이 없는 이 경로와 무관.
     */
    public AuthResponse loginWithGoogle(String idToken) {
        var identity = google.verify(idToken);

        // 이메일이 없는(또는 빈) 아이덴티티는 거부 — 빈 문자열로 조회하면 서로 다른
        // 사용자가 같은 "" 계정으로 병합된다.
        if (identity.email() == null || identity.email().isBlank()) {
            throw new IllegalArgumentException("Google 계정에서 이메일을 확인할 수 없어요.");
        }
        // 구글이 소유를 검증하지 않은 주소는 신뢰하지 않는다 — 검증되지 않은 주소로
        // 남의 계정을 주장하면 비밀번호 없이 워크스페이스를 탈취할 수 있다.
        if (!identity.emailVerified()) {
            throw new IllegalArgumentException("Google 계정의 이메일이 인증되지 않았어요. 인증 후 다시 시도해주세요.");
        }

        // 구글이 주는 철자도 우리 정규형으로 맞춰야 기존 계정을 찾는다 — 안 그러면
        // 같은 사람에게 워크스페이스가 하나 더 생긴다.
        String googleEmail = User.normalizeEmail(identity.email());
        User user = users.findByEmail(googleEmail).orElse(null);
        if (user == null) {
            // 일반 가입과 같은 입구 방어 — 일회용 도메인은 구글 경로로도 못 들어온다
            if (DisposableEmailDomains.isDisposable(googleEmail)) {
                throw new IllegalArgumentException("일회용 이메일 주소로는 가입할 수 없어요.");
            }
            assertBetaCapacity();   // 구글 즉석 가입도 같은 정원을 탄다
            // 즉석 가입 — 일반 가입과 같은 구도 (워크스페이스 = 테넌트, 첫 계정 = ADMIN)
            Workspace workspace = workspaces.save(
                    Workspace.of(googleEmail.split("@")[0] + " 워크스페이스"));
            User created = User.registerSocial(googleEmail, identity.displayName(),
                    "GOOGLE", identity.subject());
            created.setWorkspaceId(workspace.getId());
            created.setRole("ADMIN");
            // 위에서 emailVerified 를 강제했으므로 여기 도달하면 구글이 소유를 검증한 주소다
            created.setEmailVerifiedAt(java.time.Instant.now());
            User saved = users.save(created);
            return new AuthResponse(tokens.issue(saved, io.github.ahrimjang.mail.core.domain.LoginMethod.GOOGLE), saved.getEmail(), saved.getDisplayName(),
                    workspace.getName(), saved.getRole(), saved.isEmailVerified());
        }

        // 기존 계정 연결 로그인 — 진입부에서 emailVerified 를 강제했으므로 같은 메일함
        // 소유를 구글이 검증한 경우만 여기 온다.
        assertActive(user);   // 비활성화된 멤버는 구글 로그인으로도 들어오지 못한다
        boolean dirty = false;
        if (user.getProviderSubject() == null) {
            user.setProviderSubject(identity.subject());
            dirty = true;
        }
        if (!user.isEmailVerified()) {
            user.setEmailVerifiedAt(java.time.Instant.now());   // 구글 검증으로 우리 인증도 갈음
            dirty = true;
        }
        if (dirty) {
            users.save(user);
        }
        String workspaceName = workspaces.findById(user.getWorkspaceId())
                .map(Workspace::getName)
                .orElse(null);
        return new AuthResponse(tokens.issue(user, io.github.ahrimjang.mail.core.domain.LoginMethod.GOOGLE), user.getEmail(), user.getDisplayName(),
                workspaceName, user.getRole(), user.isEmailVerified());
    }
}
