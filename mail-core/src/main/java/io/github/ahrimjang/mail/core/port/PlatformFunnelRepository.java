package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.common.OpsFunnelView;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * 플랫폼 운영자 화면의 가입→결제 퍼널 집계. 전 테넌트를 가로지르는 조회라
 * {@code PlatformOpsService} 만 쓴다(테넌트 격리의 의도적 예외).
 */
public interface PlatformFunnelRepository {

    /** 가입 주(월요일 시작)별 코호트 — {@code since} 이후 가입분, 최근 주부터. */
    List<OpsFunnelView.Week> weeklyCohorts(Instant since, ZoneId zone, int warmupThreshold);

    /** 전체 기간 합계({@code weekStart} 는 null). */
    OpsFunnelView.Week total(int warmupThreshold);

    /** 가입 유입 경로별 누적 퍼널 — 가입 많은 순. 행의 weekStart 자리에 경로 이름(없는 가입은 null). */
    List<OpsFunnelView.Week> byRef(int warmupThreshold);

    /** 주 용도별 누적 퍼널 — 가입 많은 순. 행의 weekStart 자리에 용도(정하지 않았으면 null). */
    List<OpsFunnelView.Week> byPurpose(int warmupThreshold);

    /** 플랜별 워크스페이스 수 — 유료 워크스페이스 수 계산용. */
    Map<String, Long> workspacesByPlan();

    /** 자동 결제 대상(구독 행이 있는) 워크스페이스의 플랜별 수 — 월 반복 매출 계산용. */
    Map<String, Long> billedWorkspacesByPlan();
}
