package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.MessageStatus;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.PlatformAlertRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 플랫폼 전체 일 발송 상한 — 전 테넌트 합산 발송량에 우리가 정한 천장을 둔다.
 * 발송 인프라 비용은 플랫폼이 내므로, 알림이 아니라 <b>실제로 멈추는</b> 장치가 하나 필요하다.
 *
 * <p>집행 지점은 다른 게이트와 같이 등록 시점이다(캠페인 등록·트랜잭셔널 호출).
 * 진행 중인 캠페인은 끝까지 나가고, 발송 핫패스에는 조회를 얹지 않는다. 그래서 예산은
 * "오늘 나간 수 + 이번 대상 수"로 본다 — 등록을 통과한 뒤에는 막을 곳이 없기 때문이다.
 * 이미 등록돼 대기 중인 물량은 세지 않으므로 상한은 근사치다(조금 넘을 수 있다).
 *
 * <p>상한 {@code 0} = 무제한(개발 기본). 운영 값은 {@code APP_PLATFORM_DAILY_SEND_CAP}.
 * 운영자에게는 {@value #WARN_PERCENT}% 도달과 상한 도달을 각각 하루 한 번 알린다.
 */
@Service
public class PlatformSendCapService {

    private static final Logger log = LoggerFactory.getLogger(PlatformSendCapService.class);
    static final int WARN_PERCENT = 80;

    private final MailMessageRepository messages;
    private final PlatformAlertRepository alerts;
    private final UserRepository users;
    private final NotificationService notifications;
    private final MailSender sender;
    private final long dailyCap;
    private final Clock clock;

    // 생성자가 둘(운영용/테스트용 Clock 주입)이라 Spring 이 고를 쪽을 명시해야 한다
    @Autowired
    public PlatformSendCapService(MailMessageRepository messages, PlatformAlertRepository alerts,
                                  UserRepository users, NotificationService notifications, MailSender sender,
                                  @Value("${app.platform.daily-send-cap:0}") long dailyCap) {
        this(messages, alerts, users, notifications, sender, dailyCap, Clock.systemDefaultZone());
    }

    PlatformSendCapService(MailMessageRepository messages, PlatformAlertRepository alerts,
                           UserRepository users, NotificationService notifications, MailSender sender,
                           long dailyCap, Clock clock) {
        this.messages = messages;
        this.alerts = alerts;
        this.users = users;
        this.notifications = notifications;
        this.sender = sender;
        this.dailyCap = dailyCap;
        this.clock = clock;
    }

    /**
     * 등록 게이트. 오늘 발송량에 이번 대상 수를 더해 상한을 넘으면 거부한다.
     *
     * @param targetCount 이번 등록이 보낼 수신자 수(트랜잭셔널은 1)
     */
    public void assertWithinDailyCap(long targetCount) {
        if (dailyCap <= 0) {
            return;
        }
        LocalDate today = LocalDate.now(clock);
        Instant startOfDay = today.atStartOfDay(clock.getZone()).toInstant();
        long sentToday = messages.countByStatusSince(MessageStatus.SENT, startOfDay);

        if (sentToday >= dailyCap) {
            alertOperators("reached", today, String.format(
                    "오늘 플랫폼 전체 발송량이 일 상한(%,d통)에 도달했습니다. 내일 0시까지 신규 캠페인 등록과 "
                            + "트랜잭셔널 발송이 거부됩니다. 상한은 APP_PLATFORM_DAILY_SEND_CAP 로 조정합니다.", dailyCap));
            throw new PlatformCapReachedException(
                    "오늘은 서비스 전체 발송량이 가득 찼어요. 내일 다시 등록해주세요. 급한 발송은 문의해주세요.");
        }
        if (sentToday + targetCount > dailyCap) {
            alertOperators("oversize", today, String.format(
                    "일 상한(%,d통)의 남은 물량(%,d통)보다 큰 등록(%,d명)이 거부됐습니다. 정상 고객이라면 "
                            + "APP_PLATFORM_DAILY_SEND_CAP 을 올려야 합니다.", dailyCap, dailyCap - sentToday, targetCount));
            throw new PlatformCapReachedException(String.format(
                    "오늘 서비스 전체에서 더 보낼 수 있는 양은 %,d통인데 이번 대상은 %,d명이에요. "
                            + "대상을 줄이거나 내일 다시 등록해주세요.", dailyCap - sentToday, targetCount));
        }
        if ((sentToday + targetCount) * 100 >= dailyCap * WARN_PERCENT) {
            alertOperators("warn", today, String.format(
                    "오늘 플랫폼 전체 발송량이 일 상한(%,d통)의 %d%%에 닿았습니다(발송 %,d통 + 방금 등록 %,d명). "
                            + "상한에 닿으면 신규 등록이 거부됩니다.", dailyCap, WARN_PERCENT, sentToday, targetCount));
        }
    }

    /** 운영자 알림 — 종류×날짜마다 한 번. 알림 실패가 등록 판정을 바꾸지 않게 전부 삼킨다. */
    private void alertOperators(String kind, LocalDate day, String message) {
        try {
            if (!alerts.claim("daily-send-cap:" + kind + ":" + day)) {
                return;
            }
            log.warn("플랫폼 일 발송 상한 알림({}): {}", kind, message);
            for (User operator : users.findPlatformOperators()) {
                notifications.platformAlert(operator.getWorkspaceId(), message);
                try {
                    sender.send(operator.getEmail(), "[Outpace 운영] 플랫폼 일 발송 상한 알림",
                            "<div style=\"font-family:sans-serif;max-width:480px;margin:0 auto;padding:24px\">"
                                    + "<h2 style=\"margin:0 0 12px\">플랫폼 일 발송 상한</h2>"
                                    + "<p style=\"color:#555;line-height:1.7\">" + message + "</p></div>",
                            null, "Outpace", null);
                } catch (Exception e) {
                    log.error("상한 알림 메일 발송 실패: user={}", operator.getId(), e);
                }
            }
        } catch (Exception e) {
            log.error("상한 알림 처리 실패: kind={}", kind, e);
        }
    }
}
