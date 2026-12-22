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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsageAlertServiceTest {

    private static final long WS = 7L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final Clock CLOCK =
            Clock.fixed(LocalDate.of(2026, 12, 22).atTime(11, 0).atZone(ZONE).toInstant(), ZONE);
    private static final Instant MONTH_START = LocalDate.of(2026, 12, 1).atStartOfDay(ZONE).toInstant();

    @Mock
    private WorkspaceRepository workspaces;
    @Mock
    private MailMessageRepository messages;
    @Mock
    private PlatformAlertRepository alerts;
    @Mock
    private NotificationRepository notifications;
    @Mock
    private UserRepository users;
    @Mock
    private MailSender sender;

    private UsageAlertService service;
    private Workspace workspace;

    @BeforeEach
    void setUp() {
        service = new UsageAlertService(workspaces, messages, alerts, notifications, users, sender,
                "https://console.example", CLOCK);
        workspace = Workspace.of("한도사");
        workspace.setId(WS);                       // 스타터 — 월 1,000통
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(workspace));
        User admin = mock(User.class);
        lenient().when(admin.getRole()).thenReturn("ADMIN");
        lenient().when(admin.getEmail()).thenReturn("admin@corp.example");
        User operator = mock(User.class);
        lenient().when(operator.getRole()).thenReturn("OPERATOR");
        lenient().when(users.findByWorkspaceId(WS)).thenReturn(List.of(admin, operator));
    }

    private void sentThisMonth(long count) {
        when(messages.countSentByWorkspaceSince(WS, MONTH_START)).thenReturn(count);
    }

    @Test
    void belowEightyPercent_nothingIsSent() {
        sentThisMonth(799);

        service.checkAfterCampaign(WS);

        verifyNoInteractions(alerts, notifications, sender);
    }

    @Test
    void crossingEightyPercent_notifiesAdminsOnce_withAnUpgradeLink() {
        sentThisMonth(800);
        when(alerts.claim("usage:80:7:2026-12")).thenReturn(true);

        service.checkAfterCampaign(WS);

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notifications).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(UsageAlertService.TYPE_USAGE_WARNING);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        // 관리자에게만 — 운영 멤버(OPERATOR)는 결제 권한이 없다
        verify(sender).send(eq("admin@corp.example"), anyString(), body.capture(), any(), any(), any());
        assertThat(body.getValue()).contains("https://console.example/pricing");
    }

    @Test
    void laterCampaignsInTheSameMonth_doNotRepeatTheWarning() {
        sentThisMonth(900);
        when(alerts.claim("usage:80:7:2026-12")).thenReturn(false);

        service.checkAfterCampaign(WS);

        verifyNoInteractions(notifications, sender);
    }

    @Test
    void reachingTheLimit_sendsItsOwnNotice_evenIfTheWarningAlreadyWent() {
        sentThisMonth(1_000);
        when(alerts.claim("usage:100:7:2026-12")).thenReturn(true);

        service.checkAfterCampaign(WS);

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notifications).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(UsageAlertService.TYPE_USAGE_LIMIT_REACHED);
        verify(alerts, never()).claim("usage:80:7:2026-12");
    }

    @Test
    void plansWithoutALimit_areNeverCounted() {
        workspace.setPlan(Plan.ENTERPRISE);

        service.checkAfterCampaign(WS);

        verifyNoInteractions(messages, alerts, notifications, sender);
    }

    @Test
    void aFailureHere_neverReachesTheCaller() {
        when(workspaces.findById(WS)).thenThrow(new RuntimeException("db down"));

        assertThatCode(() -> service.checkAfterCampaign(WS)).doesNotThrowAnyException();
    }
}
