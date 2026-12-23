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

    private void stored(boolean adDefault, String name, String email, String phone, String address) {
        when(settings.find(WS)).thenReturn(Optional.of(new Settings(adDefault, name, email, phone, address)));
    }

    private void storedComplete(String name) {
        stored(true, name, "hello@acme.example", "02-000-0000", "서울시 ○○구 ○○로 12");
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
        storedComplete("Acme <주>");

        String html = service.appendSenderInfo("<html><body><p>본문</p></body></html>");

        // 명칭 · 주소 · 전화번호 · 전자우편주소 — 네 항목이 모두 들어간다
        assertThat(html).contains("전송자: Acme &lt;주&gt; · 서울시 ○○구 ○○로 12 · 02-000-0000 · hello@acme.example");
        assertThat(html.indexOf("전송자:")).isLessThan(html.indexOf("</body>"));
        assertThat(html.indexOf("전송자:")).isGreaterThan(html.indexOf("<p>본문</p>"));
    }

    @Test
    void whenTheRequestDoesNotSay_theWorkspaceDefaultDecides() {
        storedComplete("Acme");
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
    void anAdvertisingMail_needsAllFourSenderDetails() {
        // 예전 한 칸짜리 연락처에서 옮겨 온 상태 — 명칭과 주소만 있다
        stored(true, "Acme", null, null, "02-000-0000 · 서울시");
        assertThatThrownBy(() -> service.assertSenderInfoPresent())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("전자우편주소");

        stored(true, "Acme", "hello@acme.example", "02-000-0000", null);
        assertThatThrownBy(() -> service.assertSenderInfoPresent()).isInstanceOf(IllegalStateException.class);

        storedComplete("Acme");
        assertThatCode(() -> service.assertSenderInfoPresent()).doesNotThrowAnyException();
        assertThat(service.current().senderInfoComplete()).isTrue();
    }

    @Test
    void onlyAdminsCanChangeTheSettings() {
        when(ctx.isAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.update(new AdSettingsView(true, "Acme", null, "02-000-0000", null, false)))
                .isInstanceOf(ForbiddenException.class);
        verify(settings, never()).save(any(), any());
    }

    @Test
    void saving_trimsValues_andStoresBlankAsEmpty() {
        when(ctx.isAdmin()).thenReturn(true);
        when(settings.find(WS)).thenReturn(Optional.empty());

        service.update(new AdSettingsView(true, "  Acme  ", " hello@acme.example ", "   ", null, true));

        verify(settings).save(WS, new Settings(true, "Acme", "hello@acme.example", null, null));
    }

    @Test
    void aMalformedSenderEmail_isRejected() {
        when(ctx.isAdmin()).thenReturn(true);

        assertThatThrownBy(() -> service.update(new AdSettingsView(true, "Acme", "not-an-email", null, null, false)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(settings, never()).save(any(), any());
    }
}
