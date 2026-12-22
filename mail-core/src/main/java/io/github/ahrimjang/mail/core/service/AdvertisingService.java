package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.AdSettingsView;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository.Settings;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.springframework.stereotype.Service;

/**
 * 광고성 정보 표기 — 광고 메일로 지정된 캠페인의 제목 앞에 표기를 붙이고, 본문 끝에 전송자
 * 명칭·연락처를 넣는다(정보통신망법 50조의 표기 의무를 도구로 받쳐 주는 장치. 수신거부 안내는
 * 모든 메일에 발송 시점에 따로 붙는다 — {@code TrackingRewriter}).
 *
 * <p>적용 시점은 캠페인 등록과 테스트 발송이다. 등록 때 제목·본문 스냅샷에 반영하므로 발송
 * 경로는 건드리지 않고, A/B 의 두 안에도 같은 표기가 들어간다.
 *
 * <p><b>표기 문구·위치는 이 클래스의 상수에 모았다.</b> 정확한 법정 요건(문구, 전송자 정보의 항목)은
 * 법률 검토 대상이라, 바뀌면 여기만 고치면 되게 한다.
 */
@Service
public class AdvertisingService {

    /** 제목 맨 앞에 붙는 표기. */
    static final String SUBJECT_LABEL = "(광고)";
    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 300;

    private final AdSettingsRepository settings;
    private final TrackingRewriter rewriter;
    private final WorkspaceContext ctx;

    public AdvertisingService(AdSettingsRepository settings, TrackingRewriter rewriter, WorkspaceContext ctx) {
        this.settings = settings;
        this.rewriter = rewriter;
        this.ctx = ctx;
    }

    // ── 설정 (콘솔) ───────────────────────────────────────────────────────

    /** 내 워크스페이스의 설정 — 멤버 누구나 본다(캠페인 작성 화면이 기본값을 읽는다). */
    public AdSettingsView current() {
        Settings s = settingsOf(ctx.currentWorkspaceId());
        return new AdSettingsView(s.adDefault(), s.senderName(), s.senderContact());
    }

    /** 설정 저장 (ADMIN). */
    public AdSettingsView update(AdSettingsView request) {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("workspace admin role required");
        }
        String name = trimToNull(request.senderName());
        String contact = trimToNull(request.senderContact());
        if (name != null && name.length() > MAX_NAME) {
            throw new IllegalArgumentException("전송자 명칭은 " + MAX_NAME + "자 이내로 입력해주세요.");
        }
        if (contact != null && contact.length() > MAX_CONTACT) {
            throw new IllegalArgumentException("전송자 연락처는 " + MAX_CONTACT + "자 이내로 입력해주세요.");
        }
        settings.save(ctx.currentWorkspaceId(), new Settings(request.adDefault(), name, contact));
        return current();
    }

    // ── 적용 (캠페인 등록·테스트 발송) ──────────────────────────────────────

    /** 이번 발송이 광고성인가 — 요청이 정했으면 그 값, 안 정했으면 워크스페이스 기본값. */
    public boolean resolve(Boolean requested) {
        return requested != null ? requested : settingsOf(ctx.currentWorkspaceId()).adDefault();
    }

    /** 광고 메일을 보내려면 전송자 명칭·연락처가 있어야 한다 — 없으면 등록 단계에서 알려 준다. */
    public void assertSenderInfoPresent() {
        if (!settingsOf(ctx.currentWorkspaceId()).hasSenderInfo()) {
            throw new IllegalStateException(
                    "광고성 메일에는 전송자 명칭과 연락처를 함께 표시해야 해요. 관리 페이지의 '광고성 메일 표기'에서 먼저 입력해주세요.");
        }
    }

    /** 제목 앞에 표기를 붙인다. 이미 표기로 시작하면 그대로 둔다. */
    public String labelSubject(String subject) {
        if (subject == null) {
            return null;
        }
        String trimmed = subject.stripLeading();
        return trimmed.startsWith(SUBJECT_LABEL) ? subject : SUBJECT_LABEL + " " + trimmed;
    }

    /** 본문 끝(문서면 {@code </body>} 앞)에 전송자 명칭·연락처를 넣는다. */
    public String appendSenderInfo(String body) {
        if (body == null) {
            return null;
        }
        Settings s = settingsOf(ctx.currentWorkspaceId());
        return rewriter.appendInsideBody(body, senderInfoHtml(s.senderName(), s.senderContact()));
    }

    /** 전송자 정보 블록 — 문구와 모양을 바꾸려면 여기만 고친다. */
    static String senderInfoHtml(String name, String contact) {
        return "<div style=\"margin-top:24px;padding-top:12px;border-top:1px solid #e5e7eb;"
                + "font-size:12px;line-height:1.6;color:#6b7280;text-align:center\">"
                + "전송자: " + escape(name) + " · 연락처: " + escape(contact)
                + "</div>";
    }

    private Settings settingsOf(Long workspaceId) {
        return settings.find(workspaceId).orElse(Settings.NONE);
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
