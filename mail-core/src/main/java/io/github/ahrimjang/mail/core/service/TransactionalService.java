package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.CampaignStatus;
import io.github.ahrimjang.mail.common.TransactionalRequest;
import io.github.ahrimjang.mail.core.domain.Campaign;
import io.github.ahrimjang.mail.core.domain.MailMessage;
import io.github.ahrimjang.mail.core.domain.Template;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailQueue;
import io.github.ahrimjang.mail.core.port.TemplateRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Use case for one-off transactional sends (welcome mail, receipts, ...).
 *
 * <p>The template is rendered with the request variables immediately, then
 * wrapped in a single-recipient campaign so the whole existing pipeline —
 * queue, tracking, suppression, metrics — is reused unchanged.
 */
@Service
public class TransactionalService {

    private final TemplateRepository templates;
    private final CampaignRepository campaigns;
    private final MailMessageRepository messages;
    private final MailQueue mailQueue;
    private final TemplateRenderer renderer;

    /** Who is acting, for which tenant — resolved by the API adapter per request. */
    private final WorkspaceContext ctx;
    private final EmailVerificationService verification;
    private final SendingSuspensionService suspensionGuard;
    private final PlanLimits planLimits;
    private final TransactionalRateLimiter rateLimiter;
    private final PlatformSendCapService platformCap;

    public TransactionalService(TemplateRepository templates, CampaignRepository campaigns,
                                MailMessageRepository messages, MailQueue mailQueue, TemplateRenderer renderer,
                           WorkspaceContext ctx, EmailVerificationService verification,
                           SendingSuspensionService suspensionGuard, PlanLimits planLimits,
                           TransactionalRateLimiter rateLimiter, PlatformSendCapService platformCap) {
        this.platformCap = platformCap;
        this.planLimits = planLimits;
        this.rateLimiter = rateLimiter;
        this.ctx = ctx;
        this.verification = verification;
        this.suspensionGuard = suspensionGuard;
        this.templates = templates;
        this.campaigns = campaigns;
        this.messages = messages;
        this.mailQueue = mailQueue;
        this.renderer = renderer;
    }

    /**
     * Render the template with the request variables and enqueue a
     * single-recipient campaign. Returns the created campaign's id.
     */
    public Long send(TransactionalRequest request) {
        // 캠페인 등록과 같은 게이트 — 미인증 계정은 발송 경로가 잠긴다
        verification.assertCurrentUserVerified();
        suspensionGuard.assertNotSuspended(ctx.currentWorkspaceId());
        // 주소 품질 — 캠페인 등록·CSV 임포트와 같은 검증기(구문·테스트 도메인·대형 도메인 오타)
        if (request.recipient() == null || !EmailAddressValidator.isSendable(request.recipient())) {
            String suggestion = request.recipient() == null
                    ? null : EmailAddressValidator.suggestionFor(request.recipient());
            throw new IllegalArgumentException(suggestion == null
                    ? "보낼 수 없는 수신자 주소입니다: " + request.recipient()
                    : "보낼 수 없는 수신자 주소입니다: " + request.recipient() + " (혹시 " + suggestion + " ?)");
        }
        // 플랜 월 한도 — 캠페인 등록과 같은 검사(대상 1명)
        Long workspaceId = ctx.currentWorkspaceId();
        planLimits.assertCampaignRegistrationAllowed(workspaceId, 1);
        // 플랫폼 전체 일 발송 상한
        platformCap.assertWithinDailyCap(1);
        // 분당 호출 상한 — 맨 마지막에 둔다(다른 게이트에서 거부된 요청이 호출 예산을 쓰지 않게)
        rateLimiter.acquire(workspaceId, planLimits.planOf(workspaceId));
        Template template = templates.findById(request.templateId())
                .filter(t -> t.getWorkspaceId() == null || t.getWorkspaceId().equals(ctx.currentWorkspaceId()))
                .orElseThrow(() -> new NoSuchElementException("template not found: " + request.templateId()));
        Map<String, String> vars = request.variables() == null ? Map.of() : request.variables();

        Campaign campaign = Campaign.draft(
                renderer.render(template.getSubject(), vars),
                renderer.render(template.getHtmlBody(), vars));
        campaign.setWorkspaceId(ctx.currentWorkspaceId());
        campaign.setCreatedBy(ctx.currentUserEmail());
        campaign.setStatus(CampaignStatus.QUEUED);
        campaign.setEnqueuedAt(java.time.Instant.now()); // transactional sends are always immediate
        campaign.setTemplateId(template.getId());
        Campaign saved = campaigns.save(campaign);

        List<MailMessage> savedMessages = messages.saveAll(
                List.of(MailMessage.queued(saved.getId(), request.recipient())));
        savedMessages.forEach(m -> mailQueue.enqueue(m.getId()));

        return saved.getId();
    }
}
