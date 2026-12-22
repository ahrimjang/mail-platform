package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Notification;
import io.github.ahrimjang.mail.core.domain.Plan;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.NotificationRepository;
import io.github.ahrimjang.mail.core.port.PlatformAlertRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;

/**
 * 월 발송량 한도 안내 — 한도의 {@value #WARN_PERCENT}% 와 100% 에 처음 닿았을 때 관리자에게
 * 인앱 알림과 메일을 한 번씩 보낸다(BILLING-policy 4절, 요금제 FAQ 의 "미리 안내").
 *
 * <p>판정은 캠페인 완료 시점에만 한다(완료 claim 의 승자가 부른다 — 워커 경로이므로
 * {@code WorkspaceContext} 를 쓰지 않는다). 발송 한 통마다 세지 않는다: 발송 핫패스에 조회를
 * 얹지 않기 위해서고, 한도가 실제로 집행되는 곳도 다음 캠페인 등록 시점이라 그 전에만 알리면 된다.
 *
 * <p>"이번 달 한 번"은 알림 키를 넣는 INSERT 가 보장한다({@code usage:80:{워크스페이스}:{연-월}}) —
 * 같은 달에 캠페인이 몇 개 끝나도, 워커가 여럿이어도 한 번만 이긴다.
 */
@Service
public class UsageAlertService {

    private static final Logger log = LoggerFactory.getLogger(UsageAlertService.class);
    static final int WARN_PERCENT = 80;
    static final String TYPE_USAGE_WARNING = "USAGE_WARNING";
    static final String TYPE_USAGE_LIMIT_REACHED = "USAGE_LIMIT_REACHED";

    private final WorkspaceRepository workspaces;
    private final MailMessageRepository messages;
    private final PlatformAlertRepository alerts;
    private final NotificationRepository notifications;
    private final UserRepository users;
    private final MailSender sender;
    private final String consoleUrl;
    private final Clock clock;

    // 생성자가 둘(운영용/테스트용 Clock 주입)이라 Spring 이 고를 쪽을 명시해야 한다
    @Autowired
    public UsageAlertService(WorkspaceRepository workspaces, MailMessageRepository messages,
                             PlatformAlertRepository alerts, NotificationRepository notifications,
                             UserRepository users, MailSender sender,
                             @Value("${app.console-url:http://localhost:5175}") String consoleUrl) {
        this(workspaces, messages, alerts, notifications, users, sender, consoleUrl, Clock.systemDefaultZone());
    }

    UsageAlertService(WorkspaceRepository workspaces, MailMessageRepository messages,
                      PlatformAlertRepository alerts, NotificationRepository notifications,
                      UserRepository users, MailSender sender, String consoleUrl, Clock clock) {
        this.workspaces = workspaces;
        this.messages = messages;
        this.alerts = alerts;
        this.notifications = notifications;
        this.users = users;
        this.sender = sender;
        this.consoleUrl = consoleUrl;
        this.clock = clock;
    }

    /** 캠페인이 끝난 직후 — 이 워크스페이스의 이번 달 사용량이 안내 지점을 넘었는지 본다. */
    public void checkAfterCampaign(Long workspaceId) {
        if (workspaceId == null) {
            return;
        }
        try {
            Workspace workspace = workspaces.findById(workspaceId).orElse(null);
            Plan plan = workspace == null ? null : workspace.getPlan();
            if (plan == null || plan.monthlySendLimit() == null) {
                return;   // 한도 없는 플랜
            }
            long limit = plan.monthlySendLimit();
            YearMonth month = YearMonth.now(clock);
            Instant monthStart = month.atDay(1).atStartOfDay(clock.getZone()).toInstant();
            long sent = messages.countSentByWorkspaceSince(workspaceId, monthStart);

            if (sent >= limit) {
                if (alerts.claim("usage:100:" + workspaceId + ":" + month)) {
                    notifyAdmins(workspaceId, TYPE_USAGE_LIMIT_REACHED,
                            String.format("이번 달 발송 한도(%,d통)에 도달했어요. 새 캠페인 등록이 잠깁니다 — "
                                    + "플랜을 올리면 바로 이어서 보낼 수 있어요.", limit),
                            "[Outpace] 이번 달 발송 한도에 도달했습니다",
                            String.format("이번 달 발송량이 <b>%s 플랜 한도 %,d통</b>에 도달했습니다.<br><br>"
                                    + "새 캠페인 등록과 트랜잭셔널 발송은 다음 달 1일까지 잠깁니다. 이미 발송 중인 캠페인은 "
                                    + "끝까지 나갑니다.<br>플랜을 올리면 새 한도가 즉시 적용됩니다.", plan.name(), limit));
                }
            } else if (sent * 100 >= limit * WARN_PERCENT) {
                if (alerts.claim("usage:80:" + workspaceId + ":" + month)) {
                    notifyAdmins(workspaceId, TYPE_USAGE_WARNING,
                            String.format("이번 달 발송 한도의 %d%%를 썼어요(%,d / %,d통). 한도에 닿으면 새 캠페인 "
                                    + "등록이 잠깁니다.", sent * 100 / limit, sent, limit),
                            "[Outpace] 이번 달 발송 한도의 80%를 사용했습니다",
                            String.format("이번 달 발송량이 <b>%,d통</b>으로, %s 플랜 한도 %,d통의 %d%%입니다.<br><br>"
                                    + "한도에 도달하면 새 캠페인 등록이 잠기고(발송 중인 캠페인은 끝까지 나갑니다), "
                                    + "다음 달 1일에 초기화됩니다.<br>이번 달에 더 보낼 계획이라면 미리 플랜을 올려 두세요.",
                                    sent, plan.name(), limit, sent * 100 / limit));
                }
            }
        } catch (Exception e) {
            // 안내는 부속이다 — 실패가 완료 처리로 번지지 않게 한다
            log.error("사용량 안내 판정 실패: workspace={}", workspaceId, e);
        }
    }

    private void notifyAdmins(Long workspaceId, String type, String title, String subject, String html) {
        log.info("사용량 안내 발행: workspace={} type={}", workspaceId, type);
        notifications.save(Notification.of(workspaceId, type, title, null));
        String link = consoleUrl + "/pricing";
        String body = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px">
                  <h2 style="margin:0 0 12px">발송량 안내</h2>
                  <p style="color:#555;line-height:1.7">%s</p>
                  <p style="margin:24px 0">
                    <a href="%s" style="background:#4f46e5;color:#fff;padding:12px 20px;
                       border-radius:8px;text-decoration:none;font-weight:700">플랜 살펴보기</a>
                  </p>
                </div>
                """.formatted(html, link);
        for (User user : users.findByWorkspaceId(workspaceId)) {
            if (!"ADMIN".equals(user.getRole())) {
                continue;
            }
            try {
                sender.send(user.getEmail(), subject, body, null, "Outpace", null);
            } catch (Exception e) {
                log.error("사용량 안내 메일 발송 실패: workspace={} user={}", workspaceId, user.getId(), e);
            }
        }
    }
}
