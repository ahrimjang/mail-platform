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

    /** 유예가 끝났고 아직 파기되지 않은 신청 — 오래된 것부터. */
    List<Closure> findDue(Instant now, int limit);

    /** 삭제 대상 워크스페이스에 무엇이 얼마나 있는지(모의 실행 보고용). */
    Footprint footprint(Long workspaceId);

    record Footprint(String workspaceName, String plan, long users, long contacts, long campaigns,
                     long messages, long payments, boolean activeSubscription) {
    }
}
