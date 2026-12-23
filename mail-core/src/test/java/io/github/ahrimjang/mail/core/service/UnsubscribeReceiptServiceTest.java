package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Campaign;
import io.github.ahrimjang.mail.core.domain.MailMessage;
import io.github.ahrimjang.mail.core.domain.Suppression;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository.Settings;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.SuppressionRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UnsubscribeReceiptServiceTest {

    private static final long WS = 7L;
    private static final String TOKEN = "11111111-2222-3333-4444-555555555555";

    @Mock private MailMessageRepository messages;
    @Mock private CampaignRepository campaigns;
    @Mock private WorkspaceRepository workspaces;
    @Mock private AdSettingsRepository adSettings;
    @Mock private SuppressionRepository suppressions;

    private UnsubscribeReceiptService service;

    @BeforeEach
    void setUp() {
        service = new UnsubscribeReceiptService(messages, campaigns, workspaces, adSettings, suppressions);
        MailMessage message = MailMessage.queued(3L, "a@example.com");
        Campaign campaign = mock(Campaign.class);
        lenient().when(campaign.getWorkspaceId()).thenReturn(WS);
        lenient().when(messages.findByUnsubToken(TOKEN)).thenReturn(Optional.of(message));
        lenient().when(campaigns.findById(3L)).thenReturn(Optional.of(campaign));
        lenient().when(workspaces.findById(WS)).thenReturn(Optional.of(Workspace.of("우리 동호회")));
    }

    @Test
    void theSenderName_comesFromTheAdSettings_whenPresent() {
        when(adSettings.find(WS)).thenReturn(Optional.of(new Settings(true, "Acme 상회", null, null, null)));
        when(suppressions.findByWorkspaceAndEmail(WS, "a@example.com")).thenReturn(Optional.empty());

        assertThat(service.forGlobalOptOut(TOKEN).orElseThrow().senderName()).isEqualTo("Acme 상회");
    }

    @Test
    void withoutAdSettings_theWorkspaceNameIsUsed() {
        when(adSettings.find(WS)).thenReturn(Optional.empty());

        var receipt = service.forListOptOut(TOKEN).orElseThrow();

        assertThat(receipt.senderName()).isEqualTo("우리 동호회");
        assertThat(receipt.date()).isEqualTo(LocalDate.now(ZoneId.of("Asia/Seoul")));
    }

    @Test
    void theDate_isWhenTheOptOutWasFirstRecorded() {
        when(adSettings.find(WS)).thenReturn(Optional.empty());
        Suppression recorded = Suppression.of(WS, "a@example.com", "unsubscribe");
        when(suppressions.findByWorkspaceAndEmail(WS, "a@example.com")).thenReturn(Optional.of(recorded));

        assertThat(service.forGlobalOptOut(TOKEN).orElseThrow().date())
                .isEqualTo(recorded.getCreatedAt().atZone(ZoneId.of("Asia/Seoul")).toLocalDate());
    }

    @Test
    void anUnknownToken_hasNoReceipt() {
        when(messages.findByUnsubToken("nope")).thenReturn(Optional.empty());

        assertThat(service.forGlobalOptOut("nope")).isEmpty();
    }
}
