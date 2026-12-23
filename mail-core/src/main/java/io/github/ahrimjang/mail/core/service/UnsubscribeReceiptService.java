package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.Suppression;
import io.github.ahrimjang.mail.core.domain.Workspace;
import io.github.ahrimjang.mail.core.port.AdSettingsRepository;
import io.github.ahrimjang.mail.core.port.CampaignRepository;
import io.github.ahrimjang.mail.core.port.MailMessageRepository;
import io.github.ahrimjang.mail.core.port.SuppressionRepository;
import io.github.ahrimjang.mail.core.port.WorkspaceRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * 수신거부 처리 결과 화면에 적을 내용 — 전송자 명칭과 수신거부 의사를 표시한 날짜.
 *
 * <p>공개 경로라 로그인 맥락이 없다. 토큰 → 메일 → 캠페인 → 워크스페이스로 역해석한다
 * ({@code WorkspaceContext} 를 쓰지 않는다). 전송자 명칭은 광고 표기 설정의 명칭, 없으면 워크스페이스 이름.
 */
@Service
public class UnsubscribeReceiptService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MailMessageRepository messages;
    private final CampaignRepository campaigns;
    private final WorkspaceRepository workspaces;
    private final AdSettingsRepository adSettings;
    private final SuppressionRepository suppressions;

    public UnsubscribeReceiptService(MailMessageRepository messages, CampaignRepository campaigns,
                                     WorkspaceRepository workspaces, AdSettingsRepository adSettings,
                                     SuppressionRepository suppressions) {
        this.messages = messages;
        this.campaigns = campaigns;
        this.workspaces = workspaces;
        this.adSettings = adSettings;
        this.suppressions = suppressions;
    }

    /** @param senderName 전송자 명칭 @param date 수신거부 의사를 표시한 날(한국 시간) */
    public record Receipt(String senderName, LocalDate date) {
    }

    /**
     * 전체 수신거부의 처리 결과. 같은 링크를 다시 눌러도 처음 거부한 날짜를 보여 준다.
     * 토큰을 모르면 빈 값.
     */
    public Optional<Receipt> forGlobalOptOut(String token) {
        return resolve(token, true);
    }

    /** 리스트 단위 해지의 처리 결과 — 날짜는 오늘. */
    public Optional<Receipt> forListOptOut(String token) {
        return resolve(token, false);
    }

    private Optional<Receipt> resolve(String token, boolean global) {
        return messages.findByUnsubToken(token).flatMap(m ->
                campaigns.findById(m.getCampaignId()).map(c -> {
                    Long ws = c.getWorkspaceId();
                    Instant at = global
                            ? suppressions.findByWorkspaceAndEmail(ws, m.getRecipient())
                                    .map(Suppression::getCreatedAt).orElseGet(Instant::now)
                            : Instant.now();
                    return new Receipt(senderNameOf(ws), at.atZone(KST).toLocalDate());
                }));
    }

    private String senderNameOf(Long workspaceId) {
        String configured = adSettings.find(workspaceId).map(AdSettingsRepository.Settings::senderName).orElse(null);
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return workspaces.findById(workspaceId).map(Workspace::getName).orElse("발신자");
    }
}
