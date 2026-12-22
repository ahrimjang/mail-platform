package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 자동 결제 결과를 워크스페이스 관리자에게 알린다 — 인앱 알림 + 시스템 메일.
 * 워커 경로에서 불리므로 {@code WorkspaceContext} 를 쓰지 않는다(워크스페이스 id 를 받는다).
 *
 * <p>알림은 청구의 부속이다: 여기서 무엇이 실패해도 예외를 밖으로 내지 않는다.
 * (메일이 안 나갔다고 청구 상태 반영이 막히면 같은 주기를 다시 처리하게 된다.)
 */
@Service
public class BillingNotifier {

    private static final Logger log = LoggerFactory.getLogger(BillingNotifier.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy년 M월 d일");

    private final NotificationService notifications;
    private final UserRepository users;
    private final MailSender sender;
    private final String consoleUrl;

    public BillingNotifier(NotificationService notifications, UserRepository users, MailSender sender,
                           @Value("${app.console-url:http://localhost:5175}") String consoleUrl) {
        this.notifications = notifications;
        this.users = users;
        this.sender = sender;
        this.consoleUrl = consoleUrl;
    }

    /** 월 갱신 결제가 승인됐다 — 영수증. */
    public void renewed(Long workspaceId, Plan plan, int amountKrw, LocalDate nextDue) {
        String amount = String.format("%,d원", amountKrw);
        notifications.billingEvent(workspaceId, NotificationService.TYPE_BILLING_RENEWED,
                plan.name() + " 플랜 월 요금 " + amount + "이 결제됐어요. 다음 결제일은 " + nextDue.format(DAY) + "입니다.");
        mailAdmins(workspaceId, "[Outpace] " + plan.name() + " 플랜 결제 완료 안내", mail(
                "월 요금이 결제됐습니다",
                "등록하신 카드로 <b>" + plan.name() + " 플랜</b> 월 요금 <b>" + amount + "</b>이 결제됐습니다.<br>"
                        + "다음 결제일은 <b>" + nextDue.format(DAY) + "</b>입니다.",
                "결제 이력 보기"));
    }

    /**
     * 월 갱신 결제가 거절됐다. {@code retryAt} 이 null 이면 자동 재시도를 다 썼고,
     * 그때는 {@code graceUntil}(유예 마지막 날)까지 결제되지 않으면 무료 플랜으로 내려간다.
     */
    public void declined(Long workspaceId, Plan plan, int amountKrw, String reason,
                         LocalDate retryAt, LocalDate graceUntil) {
        String amount = String.format("%,d원", amountKrw);
        String next = retryAt != null
                ? retryAt.format(DAY) + "에 다시 결제를 시도합니다."
                : "자동 재시도가 모두 실패했습니다. "
                        + (graceUntil == null ? "" : graceUntil.format(DAY) + "까지 결제되지 않으면 무료 플랜으로 전환됩니다. ")
                        + "카드를 다시 등록하면 바로 결제를 시도합니다.";
        notifications.billingEvent(workspaceId, NotificationService.TYPE_BILLING_FAILED,
                plan.name() + " 플랜 월 요금 " + amount + " 결제에 실패했어요 — " + reason + " " + next);
        mailAdmins(workspaceId, "[Outpace] 결제 실패 안내 — 카드를 확인해주세요", mail(
                "월 요금 결제에 실패했습니다",
                "<b>" + plan.name() + " 플랜</b> 월 요금 <b>" + amount + "</b> 결제가 승인되지 않았습니다.<br>"
                        + "사유: " + escape(reason) + "<br><br>" + next
                        + "<br>카드 한도·유효기간을 확인하시거나, 관리 페이지에서 다른 카드를 등록해주세요.",
                "결제 카드 확인하기"));
    }

    /** 예약해 둔 해지·하향이 결제일에 적용됐다. */
    public void scheduledChangeApplied(Long workspaceId, Plan target) {
        boolean canceled = target == Plan.STARTER;
        String line = canceled
                ? "예약하신 대로 유료 플랜이 해지되어 무료 플랜으로 전환됐어요. 자동 결제는 더 이상 없습니다."
                : "예약하신 대로 " + target.name() + " 플랜으로 변경됐어요. 이번 결제부터 새 요금이 적용됩니다.";
        notifications.billingEvent(workspaceId, NotificationService.TYPE_BILLING_PLAN_APPLIED, line);
        mailAdmins(workspaceId, canceled ? "[Outpace] 유료 플랜이 해지됐습니다" : "[Outpace] 플랜이 변경됐습니다", mail(
                canceled ? "유료 플랜이 해지됐습니다" : "플랜이 변경됐습니다",
                line + "<br><br>연락처·캠페인·분석 데이터는 그대로 보존됩니다. 한도는 새 플랜 기준으로 적용됩니다.",
                "플랜 확인하기"));
    }

    /** 유예가 끝나 무료 플랜으로 내려갔다. */
    public void downgraded(Long workspaceId, Plan from) {
        notifications.billingEvent(workspaceId, NotificationService.TYPE_BILLING_DOWNGRADED,
                "결제가 확인되지 않아 " + from.name() + " 플랜에서 무료 플랜으로 전환됐어요. 데이터는 그대로 보존됩니다.");
        mailAdmins(workspaceId, "[Outpace] 무료 플랜으로 전환됐습니다", mail(
                "무료 플랜으로 전환됐습니다",
                "<b>" + from.name() + " 플랜</b> 월 요금이 유예 기간 안에 결제되지 않아 무료 플랜으로 전환됐습니다.<br><br>"
                        + "연락처·캠페인·분석 데이터는 모두 그대로 보존됩니다. 다만 월 발송량·연락처·멤버 한도가 "
                        + "무료 플랜 기준으로 적용돼, 한도를 넘는 상태에서는 새 발송 등록과 추가가 제한됩니다.<br>"
                        + "카드를 등록하고 플랜을 다시 올리면 바로 이전처럼 사용할 수 있습니다.",
                "플랜 다시 올리기"));
    }

    private void mailAdmins(Long workspaceId, String subject, String body) {
        try {
            for (User user : users.findByWorkspaceId(workspaceId)) {
                if (!"ADMIN".equals(user.getRole())) {
                    continue;
                }
                try {
                    sender.send(user.getEmail(), subject, body, null, "Outpace", null);
                } catch (Exception e) {
                    log.error("결제 안내 메일 발송 실패: workspace={} user={}", workspaceId, user.getId(), e);
                }
            }
        } catch (Exception e) {
            log.error("결제 안내 메일 대상 조회 실패: workspace={}", workspaceId, e);
        }
    }

    private String mail(String title, String html, String button) {
        String link = consoleUrl + "/settings";
        return """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px">
                  <h2 style="margin:0 0 12px">%s</h2>
                  <p style="color:#555;line-height:1.7">%s</p>
                  <p style="margin:24px 0">
                    <a href="%s" style="background:#4f46e5;color:#fff;padding:12px 20px;
                       border-radius:8px;text-decoration:none;font-weight:700">%s</a>
                  </p>
                  <p style="color:#999;font-size:12px;line-height:1.6">이 메일은 Outpace 유료 플랜의 결제
                     안내입니다. 플랜 변경과 결제 이력은 관리 페이지에서 확인할 수 있어요.</p>
                </div>
                """.formatted(title, html, link, button);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
