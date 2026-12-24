package io.github.ahrimjang.mail.core.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 워크스페이스 탈퇴(삭제) 신청 저장소 포트. */
public interface WorkspaceClosureRepository {

    record Closure(Long workspaceId, String requestedBy, Instant requestedAt, Instant purgeAfter, Instant purgedAt) {

        /** 유예가 끝났는가 — 끝나면 취소할 수 없고 삭제 대상이다. */
        public boolean graceOver(Instant now) {
            return !purgeAfter.isAfter(now);
        }
    }

    Optional<Closure> find(Long workspaceId);

    /** 신청 claim — 이미 신청돼 있으면 false(기존 신청의 기한을 건드리지 않는다). */
    boolean request(Long workspaceId, String requestedBy, Instant now, Instant purgeAfter);

    /** 취소 claim — 유예가 남아 있을 때만 지운다. 유예가 끝났거나 신청이 없으면 false. */
    boolean cancelIfWithinGrace(Long workspaceId, Instant now);

    /** 지금 발송이 진행 중인(팬아웃·발송 중이거나 곧 나갈) 캠페인 수 — 있으면 탈퇴 신청을 받지 않는다. */
    long countActiveCampaigns(Long workspaceId);

    /** 아직 풀리지 않은 예약 캠페인의 id — 탈퇴 신청 때 취소한다. */
    List<Long> findScheduledCampaignIds(Long workspaceId);

    /** 이 워크스페이스 관리자들의 이메일(비활성화된 멤버 제외) — 신청 사실을 알린다. */
    List<String> findAdminEmails(Long workspaceId);

    /** 유예가 끝났고 아직 파기되지 않은 신청 — 오래된 것부터. */
    List<Closure> findDue(Instant now, int limit);

    /**
     * 유예가 끝난 워크스페이스의 데이터를 파기한다 — <b>되돌릴 수 없다.</b>
     *
     * <p>지우는 것: 연락처·리스트·수신거부와 동의 기록·캠페인·메일 본문·발송 기록·오픈/클릭 기록·알림·이메일·
     * 템플릿·업로드 목록·API 키·결제 수단 키·광고 표기와 구독 설정·초대·멤버 계정.
     * 남기는 것(법정 보존 대상): 결제 원장({@code payments}), 월 마감 발송량({@code workspace_usage_snapshots}),
     * 워크스페이스 이름과 정지 이력, 신청 기록(신청한 관리자 이메일), 운영자 감사 로그.
     *
     * <p>구문마다 다시 돌려도 안전하다(이미 지운 것은 0행) — 중간에 끊기면 다음 실행이 이어서 끝낸다.
     * 유예가 끝나지 않았거나 이미 파기된 신청이면 아무것도 하지 않고 빈 결과를 돌려준다.
     */
    PurgeResult purge(Long workspaceId, Instant now);

    /** @param rows 지운 행 수 합계 @param uploadFiles 디스크에서 따로 지워야 하는 업로드 파일 이름들 */
    record PurgeResult(boolean purged, long rows, List<String> uploadFiles) {
        public static final PurgeResult SKIPPED = new PurgeResult(false, 0, List.of());
    }

    /** 삭제 대상 워크스페이스에 무엇이 얼마나 있는지(모의 실행 보고용). */
    Footprint footprint(Long workspaceId);

    record Footprint(String workspaceName, String plan, long users, long contacts, long campaigns,
                     long messages, long payments, boolean activeSubscription) {
    }
}
