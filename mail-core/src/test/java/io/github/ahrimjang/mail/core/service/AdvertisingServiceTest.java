package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.AdSettingsView;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository.Settings;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdvertisingServiceTest {

    private static final long WS = 7L;

    @Mock
    private AdSettingsRepository settings;
    @Mock
    private WorkspaceContext ctx;

    private AdvertisingService service;

    @BeforeEach
    void setUp() {
        lenient().when(ctx.currentWorkspaceId()).thenReturn(WS);
        // 실제 삽입 규칙(</body> 앞)을 그대로 쓴다 — 계약에 포함된 동작이다
        service = new AdvertisingService(settings, new TrackingRewriter(null), ctx);
    }

    private void stored(boolean adDefault, String name, String contact) {
        when(settings.find(WS)).thenReturn(Optional.of(new Settings(adDefault, name, contact)));
    }

    @Test
    void theLabelGoesInFrontOfTheSubject() {
        assertThat(service.labelSubject("12월 할인 안내")).isEqualTo("(광고) 12월 할인 안내");
    }

    @Test
    void aSubjectThatAlreadyStartsWithTheLabel_isLeftAlone() {
        assertThat(service.labelSubject("(광고) 12월 할인 안내")).isEqualTo("(광고) 12월 할인 안내");
        assertThat(service.labelSubject("  (광고)12월 할인 안내")).isEqualTo("  (광고)12월 할인 안내");
    }

    @Test
    void theLabelMustLead_soOneInTheMiddleDoesNotCount() {
        assertThat(service.labelSubject("12월 (광고) 안내")).isEqualTo("(광고) 12월 (광고) 안내");
    }

    @Test
    void senderInfo_isInsertedBeforeTheClosingBodyTag_andEscaped() {
        stored(true, "Acme <주>", "02-000-0000 · 서울시");

        String html = service.appendSenderInfo("<html><body><p>본문</p></body></html>");

        assertThat(html).contains("전송자: Acme &lt;주&gt; · 연락처: 02-000-0000 · 서울시");
        assertThat(html.indexOf("전송자:")).isLessThan(html.indexOf("</body>"));
        assertThat(html.indexOf("전송자:")).isGreaterThan(html.indexOf("<p>본문</p>"));
    }

    @Test
    void whenTheRequestDoesNotSay_theWorkspaceDefaultDecides() {
        stored(true, "Acme", "02-000-0000");
        assertThat(service.resolve(null)).isTrue();
        assertThat(service.resolve(false)).isFalse();   // 캠페인별 선택이 기본값을 이긴다
    }

    @Test
    void withNoSettingsRow_nothingIsAdvertisingByDefault() {
        when(settings.find(WS)).thenReturn(Optional.empty());

        assertThat(service.resolve(null)).isFalse();
        assertThat(service.resolve(true)).isTrue();
    }

    @Test
    void anAdvertisingMail_needsBothSenderNameAndContact() {
        stored(true, "Acme", null);
        assertThatThrownBy(() -> service.assertSenderInfoPresent())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("전송자");

        stored(true, "Acme", "02-000-0000");
        assertThatCode(() -> service.assertSenderInfoPresent()).doesNotThrowAnyException();
    }

    @Test
    void onlyAdminsCanChangeTheSettings() {
        when(ctx.isAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.update(new AdSettingsView(true, "Acme", "02-000-0000")))
                .isInstanceOf(ForbiddenException.class);
        verify(settings, never()).save(any(), any());
    }

    @Test
    void saving_trimsValues_andStoresBlankAsEmpty() {
        when(ctx.isAdmin()).thenReturn(true);
        when(settings.find(WS)).thenReturn(Optional.empty());

        service.update(new AdSettingsView(true, "  Acme  ", "   "));

        verify(settings).save(WS, new Settings(true, "Acme", null));
    }
}
