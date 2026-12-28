package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.ToolUsageRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

/**
 * 공개 도구의 사용 횟수. 도구가 일을 끝낸 뒤 "한 번 썼다"만 알려 오고, 여기서는 그 날의 수를 1 올린다.
 * 넣은 값·주소·파일 이름은 받지 않는다. 로그인 없이 열린 경로라 아는 도구 이름만 받는다.
 */
@Service
public class ToolUsageService {

    /** 집계하는 도구 — 공개된 도구만. */
    static final Set<String> TOOLS = Set.of("list-cleaner");
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final ToolUsageRepository usage;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ToolUsageService(ToolUsageRepository usage) {
        this(usage, Clock.systemUTC());
    }

    ToolUsageService(ToolUsageRepository usage, Clock clock) {
        this.usage = usage;
        this.clock = clock;
    }

    /** 사용 1회를 기록한다. 모르는 도구 이름이면 아무것도 하지 않고 false. */
    public boolean record(String tool) {
        if (tool == null || !TOOLS.contains(tool)) {
            return false;
        }
        usage.increment(tool, LocalDate.now(clock.withZone(ZONE)));
        return true;
    }
}
