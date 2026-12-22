package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 구독 API 수신 동의의 증빙과 이중 동의(확인 메일) 대기열 저장소 포트. */
public interface SubscriptionConsentRepository {

    boolean doubleOptInEnabled(Long workspaceId);

    void setDoubleOptIn(Long workspaceId, boolean enabled);

    /** 동의 한 행 — {@code confirmedAt} 이 null 이면 확인 대기. */
    record Consent(Long workspaceId, String email, String firstName, String lastName, Long listId,
                   Instant requestedAt, Instant confirmedAt) {
    }

    /**
     * 확인 대기로 기록하고, 그 행의 유효한 토큰을 돌려준다.
     * 이미 대기 중인 주소의 재신청은 <b>토큰을 바꾸지 않는다</b> — 재발송 간격 때문에 메일이 다시
     * 나가지 않을 수 있는데, 토큰이 바뀌면 이미 보낸 링크가 죽는다. 확정됐던 행(연락처가 지워진 뒤의
     * 재신청)만 새 토큰으로 다시 대기가 된다. 확인 메일을 보낸 시각은 건드리지 않는다.
     */
    String savePending(Long workspaceId, String email, String firstName, String lastName, Long listId,
                     String token, String requestedIp, Instant now);

    /** 신청 즉시 확정(이중 동의를 끈 워크스페이스)으로 기록한다. 이미 행이 있으면 그대로 둔다. */
    void saveConfirmed(Long workspaceId, String email, Long listId, String token, String ip, Instant now);

    /**
     * 확인 메일 발송권을 잡는다 — 이 주소에 {@code notSince} 이후 보낸 적이 없을 때만 true.
     * 같은 주소로 연달아 신청해도 메일은 간격을 두고만 나간다.
     */
    boolean claimMailSend(Long workspaceId, String email, Instant now, Instant notSince);

    /** {@code since} 이후 이 워크스페이스가 보낸 확인 메일 수(주소 단위) — 시간당 상한 판정. */
    long countMailsSince(Long workspaceId, Instant since);

    Optional<Consent> findByToken(String token);

    /** 확정 시각·IP 를 남긴다. 이미 확정된 행은 처음 값을 지킨다. */
    void markConfirmed(String token, String ip, Instant now);

    /** 내보내기 한 줄 — 연락처의 동의 정보에 구독 API 증빙(있으면)을 붙인 것. */
    record ExportRow(String email, String consentSource, Instant consentedAt,
                     Instant requestedAt, String requestedIp, Instant confirmedAt, String confirmedIp) {
    }

    /** 워크스페이스의 연락처별 동의 기록 전체. */
    List<ExportRow> export(Long workspaceId);
}
