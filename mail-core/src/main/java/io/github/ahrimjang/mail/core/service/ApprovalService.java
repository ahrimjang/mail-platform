package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.ApprovalListView;
import io.github.ahrimjang.mail.common.ApprovalView;
import io.github.ahrimjang.mail.common.CampaignView;
import io.github.ahrimjang.mail.common.CreateCampaignRequest;
import io.github.ahrimjang.mail.core.domain.ContactList;
import io.github.ahrimjang.mail.core.domain.EmailDraft;
import io.github.ahrimjang.mail.core.port.ApprovalRepository;
import io.github.ahrimjang.mail.core.port.ContactListRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 승인 대기함 — API·에이전트·릴리스 연동이 만든 캠페인 초안을 사람이 확인하고 발송하게 한다.
 *
 * <p>여기서는 <b>발송하지 않는다.</b> 초안(DRAFT 캠페인)을 만들고 대기함에 올릴 뿐이고, 발송은 사람이 콘솔의
 * 작성 화면에서 기존 확인 창을 거쳐 누른다 — 그때 기존 등록 게이트({@code CampaignService.create})를 그대로 탄다.
 */
@Service
public class ApprovalService {

    private static final Logger log = LoggerFactory.getLogger(ApprovalService.class);
    static final int EXPIRE_DAYS = 7;
    /** 워크스페이스당 대기 초안 상한 — 키가 초안을 끝없이 쌓지 못하게 한다. */
    static final int MAX_OPEN = 50;
    /** 알림 메일 상한(워크스페이스당 시간당). 넘으면 인앱 알림만 남긴다. */
    static final int MAILS_PER_HOUR = 5;

    private final ApprovalRepository approvals;
    private final CampaignService campaigns;
    private final EmailDraftService emails;
    private final ContactListRepository lists;
    private final WorkspaceRepository workspaces;
    private final NotificationService notifications;
    private final MailSender sender;
    private final WorkspaceContext ctx;
    private final String consoleUrl;
    private final ConcurrentHashMap<Long, long[]> mailWindows = new ConcurrentHashMap<>();

    public ApprovalService(ApprovalRepository approvals, CampaignService campaigns, EmailDraftService emails,
                           ContactListRepository lists, WorkspaceRepository workspaces,
                           NotificationService notifications, MailSender sender, WorkspaceContext ctx,
                           @Value("${app.console-url:http://localhost:5175}") String consoleUrl) {
        this.approvals = approvals;
        this.campaigns = campaigns;
        this.emails = emails;
        this.lists = lists;
        this.workspaces = workspaces;
        this.notifications = notifications;
        this.sender = sender;
        this.ctx = ctx;
        this.consoleUrl = consoleUrl;
    }

    // ── 올리기 (API 키 경로) ───────────────────────────────────────────────

    /**
     * 저장해 둔 메일 초안과 리스트로 캠페인 초안을 만들어 대기함에 올린다. 발송하지 않는다.
     *
     * @param source  API | AGENT | RELEASE
     * @param keyName 올린 키의 이름(화면의 "만든 곳")
     */
    public ApprovalView submit(Long emailId, Long listId, String name, String source, Long apiKeyId, String keyName) {
        if (emailId == null || listId == null) {
            throw new IllegalArgumentException("emailId 와 listId 가 필요합니다.");
        }
        Long workspaceId = ctx.currentWorkspaceId();
        EmailDraft email = emails.ownedOrThrow(emailId);
        ContactList list = lists.findById(listId)
                .filter(l -> workspaceId.equals(l.getWorkspaceId()))
                .orElseThrow(() -> new NoSuchElementException("list not found: " + listId));
        Instant now = Instant.now();
        if (approvals.findOpen(workspaceId, now).size() >= MAX_OPEN) {
            throw new IllegalStateException("승인을 기다리는 초안이 너무 많습니다(" + MAX_OPEN + "건). 콘솔에서 발송하거나 버린 뒤 다시 시도해 주세요.");
        }
        String title = name == null || name.isBlank() ? email.getName() : name.trim();
        // 본문은 지금의 메일 초안을 그대로 담아 둔다 — 사람이 열었을 때 올린 그대로 보인다
        CampaignView draft = campaigns.saveDraft(new CreateCampaignRequest(
                email.getSubject(), email.getHtmlBody(), null, null, list.getId(), null, null, null,
                null, null, null, null, null, null, null,
                title, null, null, null, null, email.getId(), null, null));
        Long id = approvals.insert(workspaceId, draft.id(), apiKeyId, source, keyName,
                now.plus(Duration.ofDays(EXPIRE_DAYS)));
        ApprovalView view = approvals.findOpenById(workspaceId, id, now)
                .orElseThrow(() -> new NoSuchElementException("approval not found"));
        log.info("승인 대기 초안: workspace={} approval={} campaign={} source={} key={}",
                workspaceId, id, draft.id(), source, apiKeyId);
        notifyAdmins(workspaceId, view);
        return view;
    }

    // ── 콘솔 ──────────────────────────────────────────────────────────────

    public ApprovalListView list() {
        Long workspaceId = ctx.currentWorkspaceId();
        Instant now = Instant.now();
        return new ApprovalListView(approvals.findOpen(workspaceId, now), approvals.countPending(workspaceId, now),
                approvals.notifyEmailEnabled(workspaceId));
    }

    public long pendingCount() {
        return approvals.countPending(ctx.currentWorkspaceId(), Instant.now());
    }

    /** 버리기 — 캠페인 초안을 지운다. 메일 초안은 이메일 목록에 남는다. */
    public void discard(Long id) {
        Long workspaceId = ctx.currentWorkspaceId();
        ApprovalView view = approvals.findOpenById(workspaceId, id, Instant.now())
                .orElseThrow(() -> new NoSuchElementException("approval not found: " + id));
        if (approvals.markDiscarded(workspaceId, id, Instant.now())) {
            campaigns.deleteDraft(view.campaignId());
        }
    }

    /** 만료된 초안을 다시 대기로 — 기한을 오늘부터 다시 잡는다. */
    public ApprovalView renew(Long id) {
        Long workspaceId = ctx.currentWorkspaceId();
        Instant now = Instant.now();
        if (!approvals.renew(workspaceId, id, now.plus(Duration.ofDays(EXPIRE_DAYS)))) {
            throw new NoSuchElementException("approval not found: " + id);
        }
        return approvals.findOpenById(workspaceId, id, now)
                .orElseThrow(() -> new NoSuchElementException("approval not found: " + id));
    }

    /** 알림 메일 설정 (ADMIN). */
    public ApprovalListView updateNotifyEmail(boolean enabled) {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("workspace admin role required");
        }
        approvals.saveNotifyEmail(ctx.currentWorkspaceId(), enabled);
        return list();
    }

    // ── 알림 ──────────────────────────────────────────────────────────────

    private void notifyAdmins(Long workspaceId, ApprovalView v) {
        String target = (v.listName() == null ? "리스트" : v.listName()) + " · " + v.recipients() + "명";
        notifications.billingEvent(workspaceId, "APPROVAL_REQUESTED",
                "승인 대기 초안이 올라왔습니다 — \"" + v.title() + "\" (" + target + ")");
        if (!approvals.notifyEmailEnabled(workspaceId) || !acquireMail(workspaceId)) {
            return;
        }
        String workspaceName = workspaces.findById(workspaceId).map(w -> w.getName()).orElse("");
        String body = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px;color:#333;line-height:1.7">
                  <p>%s 워크스페이스에 발송 승인을 기다리는 초안이 올라왔습니다.</p>
                  <p>· 제목: %s<br>· 대상: %s<br>· 만든 곳: %s</p>
                  <p>아직 아무에게도 발송되지 않았습니다. 콘솔에서 내용을 확인하고 발송을 눌러야 나갑니다.</p>
                  <p><a href="%s/approvals">확인하기</a></p>
                  <p style="color:#999;font-size:12px">%d일 동안 승인하지 않으면 초안은 만료됩니다.<br>
                     이 알림은 승인 대기 화면에서 끌 수 있습니다.</p>
                </div>
                """.formatted(escape(workspaceName), escape(v.subject()), escape(target), escape(sourceLabel(v)),
                consoleUrl, EXPIRE_DAYS);
        for (String email : approvals.findAdminEmails(workspaceId)) {
            try {
                sender.send(email, "[Outpace] 승인을 기다리는 초안이 있습니다 — " + v.title(), body, null, "Outpace", null);
            } catch (Exception e) {
                log.error("승인 대기 알림 메일 발송 실패: workspace={}", workspaceId, e);
            }
        }
    }

    static String sourceLabel(ApprovalView v) {
        String key = v.keyName() == null ? "" : " \"" + v.keyName() + "\"";
        return switch (v.source()) {
            case "AGENT" -> "에이전트 — 키" + key;
            case "RELEASE" -> "릴리스 연동";
            default -> "API 키" + key;
        };
    }

    /** 시간당 알림 메일 상한 — 프로세스 메모리의 고정 창. */
    private boolean acquireMail(Long workspaceId) {
        long hour = System.currentTimeMillis() / 3_600_000;
        boolean[] ok = {true};
        mailWindows.compute(workspaceId, (id, w) -> {
            if (w == null || w[0] != hour) {
                return new long[]{hour, 1};
            }
            if (w[1] >= MAILS_PER_HOUR) {
                ok[0] = false;
                return w;
            }
            w[1]++;
            return w;
        });
        return ok[0];
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
