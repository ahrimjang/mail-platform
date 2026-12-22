package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.MessageStatus;
import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.MailSender;
import io.github.ahrimjang.mail.core.port.PlatformAlertRepository;
import io.github.ahrimjang.mail.core.port.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlatformSendCapServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final Instant START_OF_DAY = TODAY.atStartOfDay(ZONE).toInstant();
    private static final Clock CLOCK = Clock.fixed(TODAY.atTime(15, 0).atZone(ZONE).toInstant(), ZONE);

    @Mock
    private MailMessageRepository messages;
    @Mock
    private PlatformAlertRepository alerts;
    @Mock
    private UserRepository users;
    @Mock
    private NotificationService notifications;
    @Mock
    private MailSender sender;

    private PlatformSendCapService withCap(long cap) {
        return new PlatformSendCapService(messages, alerts, users, notifications, sender, cap, CLOCK);
    }

    private void sentToday(long count) {
        when(messages.countByStatusSince(MessageStatus.SENT, START_OF_DAY)).thenReturn(count);
    }

    private User operator() {
        User user = mock(User.class);
        when(user.getWorkspaceId()).thenReturn(3L);
        when(user.getEmail()).thenReturn("ops@corp.example");
        return user;
    }

    @Test
    void zeroCap_meansUnlimited_andNothingIsEvenCounted() {
        assertThatCode(() -> withCap(0).assertWithinDailyCap(1_000_000)).doesNotThrowAnyException();
        verifyNoInteractions(messages, alerts);
    }

    @Test
    void wellBelowTheCap_passesSilently() {
        sentToday(100);

        assertThatCode(() -> withCap(5_000).assertWithinDailyCap(50)).doesNotThrowAnyException();
        verifyNoInteractions(alerts);
    }

    @Test
    void justUnderTheCap_passes_butOperatorsAreWarnedOncePastEightyPercent() {
        sentToday(3_990);
        when(alerts.claim("daily-send-cap:warn:2026-12-22")).thenReturn(true);
        User op = operator();
        when(users.findPlatformOperators()).thenReturn(List.of(op));

        assertThatCode(() -> withCap(5_000).assertWithinDailyCap(10)).doesNotThrowAnyException();

        verify(notifications).platformAlert(eq(3L), anyString());
        verify(sender).send(eq("ops@corp.example"), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void theWarning_isNotRepeated_onceItsDailyClaimIsTaken() {
        sentToday(4_500);
        when(alerts.claim("daily-send-cap:warn:2026-12-22")).thenReturn(false);

        assertThatCode(() -> withCap(5_000).assertWithinDailyCap(10)).doesNotThrowAnyException();

        verifyNoInteractions(users, notifications, sender);
    }

    @Test
    void atTheCap_newRegistrationsAreRefused_andOperatorsAreTold() {
        sentToday(5_000);
        when(alerts.claim("daily-send-cap:reached:2026-12-22")).thenReturn(true);
        User op = operator();
        when(users.findPlatformOperators()).thenReturn(List.of(op));

        assertThatThrownBy(() -> withCap(5_000).assertWithinDailyCap(1))
                .isInstanceOf(PlatformCapReachedException.class)
                .hasMessageContaining("내일");

        verify(notifications).platformAlert(eq(3L), anyString());
    }

    @Test
    void aRegistrationLargerThanWhatIsLeft_isRefused_withTheRemainingAmount() {
        sentToday(4_000);

        assertThatThrownBy(() -> withCap(5_000).assertWithinDailyCap(1_001))
                .isInstanceOf(PlatformCapReachedException.class)
                .hasMessageContaining("1,000");
    }

    @Test
    void exactlyFillingTheCap_isAllowed() {
        sentToday(4_000);

        assertThatCode(() -> withCap(5_000).assertWithinDailyCap(1_000)).doesNotThrowAnyException();
    }

    @Test
    void anAlertFailure_neverChangesTheVerdict() {
        sentToday(4_500);
        when(alerts.claim(anyString())).thenThrow(new RuntimeException("db down"));

        assertThatCode(() -> withCap(5_000).assertWithinDailyCap(10)).doesNotThrowAnyException();
        verify(sender, never()).send(any(), any(), any(), any(), any(), any());
    }
}
