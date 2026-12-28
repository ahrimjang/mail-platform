package io.github.ahrimjang.mail.api.auth;

import io.github.ahrimjang.mail.common.AuthResponse;
import io.github.ahrimjang.mail.common.LoginRequest;
import io.github.ahrimjang.mail.common.SignupRequest;
import io.github.ahrimjang.mail.core.service.AuthService;
import io.github.ahrimjang.mail.core.service.TooManyLoginAttemptsException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public API for user signup and login, returning a signed JWT on success.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final io.github.ahrimjang.mail.core.service.PasswordResetService passwordReset;
    private final io.github.ahrimjang.mail.core.service.EmailVerificationService emailVerification;
    private final io.github.ahrimjang.mail.core.service.SignupWaitlistService waitlist;
    private final io.github.ahrimjang.mail.core.service.MemberInviteService invites;
    private final io.github.ahrimjang.mail.core.service.SignupRefService signupRefs;
    private final io.github.ahrimjang.mail.core.service.WorkspaceClosureService closures;

    public AuthController(AuthService authService,
                          io.github.ahrimjang.mail.core.service.PasswordResetService passwordReset,
                          io.github.ahrimjang.mail.core.service.EmailVerificationService emailVerification,
                          io.github.ahrimjang.mail.core.service.SignupWaitlistService waitlist,
                          io.github.ahrimjang.mail.core.service.MemberInviteService invites,
                          io.github.ahrimjang.mail.core.service.SignupRefService signupRefs,
                          io.github.ahrimjang.mail.core.service.WorkspaceClosureService closures) {
        this.closures = closures;
        this.signupRefs = signupRefs;
        this.waitlist = waitlist;
        this.invites = invites;
        this.authService = authService;
        this.passwordReset = passwordReset;
        this.emailVerification = emailVerification;
    }

    /** 재설정 메일 요청 — 계정 유무와 무관하게 항상 202 (열거 방지). */
    @PostMapping("/password-reset/request")
    public ResponseEntity<Void> requestPasswordReset(
            @RequestBody io.github.ahrimjang.mail.common.PasswordResetRequest request) {
        passwordReset.request(request.email());
        return ResponseEntity.accepted().build();
    }

    /** 가입 이메일 인증 확인 — 인증 메일 링크가 도달하는 곳 (공개, 실패는 400 + 사유). */
    @PostMapping("/verify-email")
    public ResponseEntity<Void> verifyEmail(
            @RequestBody io.github.ahrimjang.mail.common.EmailVerifyConfirm request) {
        emailVerification.confirm(request.token());
        return ResponseEntity.noContent().build();
    }

    /** 재설정 확정 — 토큰 검증 + 비밀번호 교체 (실패는 400 + 사유). */
    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmPasswordReset(
            @RequestBody io.github.ahrimjang.mail.common.PasswordResetConfirm request) {
        passwordReset.confirm(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /** 초대 내용 — 수락 화면이 "어느 워크스페이스에, 어떤 주소로" 초대됐는지 보여 준다. 없거나 만료면 404. */
    @org.springframework.web.bind.annotation.GetMapping("/invites/{token}")
    public io.github.ahrimjang.mail.common.InviteView invitePreview(
            @org.springframework.web.bind.annotation.PathVariable String token) {
        return invites.preview(token);
    }

    /** 초대 수락 — 비밀번호를 정해 계정을 만들고 바로 로그인된 응답을 받는다. */
    @PostMapping("/invites/accept")
    public ResponseEntity<AuthResponse> acceptInvite(
            @RequestBody io.github.ahrimjang.mail.common.AcceptInviteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(invites.accept(request));
    }

    /** 지금 가입할 수 있는가 — 가입 화면이 가입 폼과 대기 신청 폼 중 하나를 고르는 근거. */
    @org.springframework.web.bind.annotation.GetMapping("/signup-status")
    public io.github.ahrimjang.mail.common.SignupStatusView signupStatus() {
        return new io.github.ahrimjang.mail.common.SignupStatusView(waitlist.isSignupOpen());
    }

    @org.springframework.beans.factory.annotation.Autowired
    private io.github.ahrimjang.mail.core.service.PaidPlanInterestService paidInterest;
    @org.springframework.beans.factory.annotation.Autowired
    private io.github.ahrimjang.mail.core.port.WorkspaceContext workspaceContext;

    @org.springframework.beans.factory.annotation.Autowired
    private io.github.ahrimjang.mail.core.service.ToolUsageService toolUsage;

    /** 공개 도구 사용 1회 기록 — 도구 이름만 받는다(넣은 값은 오지 않는다). 모르는 이름이어도 같은 204. */
    @PostMapping("/tool-use")
    public ResponseEntity<Void> toolUse(@RequestBody io.github.ahrimjang.mail.common.ToolUseRequest request) {
        toolUsage.record(request.tool());
        return ResponseEntity.noContent().build();
    }

    @org.springframework.beans.factory.annotation.Autowired
    private io.github.ahrimjang.mail.core.service.FeatureInterestService featureInterest;

    /** 준비 여부를 살펴보는 기능의 알림 신청(변경 내역 페이지) — 이미 신청한 주소여도 200(created=false). */
    @PostMapping("/feature-interest")
    public io.github.ahrimjang.mail.common.PaidInterestResult requestFeatureInterest(
            @RequestBody io.github.ahrimjang.mail.common.FeatureInterestRequest request) {
        return new io.github.ahrimjang.mail.common.PaidInterestResult(featureInterest.request(
                request.feature(), request.email(), request.note(), request.ref()));
    }

    /** 유료 요금제가 열려 있는지 — 요금제·관리 화면이 결제 버튼과 알림 신청 중 하나를 고르는 공개 조회. */
    @org.springframework.web.bind.annotation.GetMapping("/paid-plans")
    public io.github.ahrimjang.mail.common.PaidPlansStatusView paidPlans() {
        return new io.github.ahrimjang.mail.common.PaidPlansStatusView(paidInterest.isPaidPlansOpen());
    }

    /** 유료 요금제 공개 전 알림 신청 — 이미 신청한 주소여도 200(created=false). 로그인 상태면 워크스페이스를 함께 남긴다. */
    @PostMapping("/paid-plan-interest")
    public io.github.ahrimjang.mail.common.PaidInterestResult requestPaidInterest(
            @RequestBody io.github.ahrimjang.mail.common.PaidInterestRequest request) {
        Long workspaceId = null;
        try {
            workspaceId = workspaceContext.currentWorkspaceId();
        } catch (RuntimeException notLoggedIn) {
            // 비로그인 신청 — 워크스페이스 없이 남긴다
        }
        return new io.github.ahrimjang.mail.common.PaidInterestResult(paidInterest.request(
                request.email(), request.plan(), request.expectedMonthlySends(), request.source(),
                request.ref(), workspaceId));
    }

    /** 가입 대기 신청 — 정원 마감 중 이메일을 남긴다. 이미 신청한 주소여도 같은 202. */
    @PostMapping("/waitlist")
    public ResponseEntity<Void> joinWaitlist(
            @RequestBody io.github.ahrimjang.mail.common.WaitlistRequest request) {
        waitlist.join(request.email());
        return ResponseEntity.accepted().build();
    }

    /** Register a new user and return a freshly issued token. */
    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@RequestBody SignupRequest request) {
        AuthResponse response = authService.signup(request);
        signupRefs.record(response.email(), request.ref());   // 유입 경로(있을 때만) — 실패해도 가입은 성공
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** 구글 로그인 — 계정이 없으면 즉석 가입. ID 토큰 검증은 서버가 한다. */
    @PostMapping("/google")
    public AuthResponse google(@RequestBody io.github.ahrimjang.mail.common.GoogleLoginRequest request) {
        AuthResponse response = authService.loginWithGoogle(request.idToken());
        closures.assertLoginAllowed(response.email());   // 탈퇴 유예가 끝난 워크스페이스는 들어올 수 없다
        // 즉석 가입으로 방금 생긴 워크스페이스에만 남는다 — 기존 계정의 로그인은 건드리지 않는다
        signupRefs.record(response.email(), request.ref());
        return response;
    }

    /** Authenticate an existing user and return a freshly issued token. */
    @PostMapping("/login")
    public AuthResponse login(@RequestBody LoginRequest request, HttpServletRequest http) {
        AuthResponse response = authService.login(request, clientIp(http));
        closures.assertLoginAllowed(response.email());   // 탈퇴 유예가 끝난 워크스페이스는 들어올 수 없다
        return response;
    }

    /**
     * 브루트포스 잠금의 IP 축 키. 프로드에서는 nginx 가 앞단이라 X-Forwarded-For 의
     * 첫 항목이 실제 클라이언트다(nginx.conf 가 심음). 헤더가 없으면 직접 연결 IP.
     */
    private static String clientIp(HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return http.getRemoteAddr();
    }

    @ExceptionHandler(TooManyLoginAttemptsException.class)
    public ResponseEntity<Map<String, String>> tooManyAttempts(TooManyLoginAttemptsException e) {
        long minutes = Math.max(1, (e.getRetryAfterSeconds() + 59) / 60);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", String.valueOf(e.getRetryAfterSeconds()))
                .body(Map.of("error", "로그인 시도가 너무 많습니다. 약 " + minutes + "분 후 다시 시도하세요."));
    }

    /** 초대 링크가 없거나 만료·사용됨. */
    @ExceptionHandler(java.util.NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(java.util.NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
