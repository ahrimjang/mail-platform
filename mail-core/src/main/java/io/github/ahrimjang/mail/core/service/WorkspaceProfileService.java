package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.WorkspaceProfileView;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.WorkspaceProfileRepository;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * 워크스페이스의 주 용도 — 가입 직후 한 번 묻고, 시작 안내(대시보드 체크리스트)의 순서에만 쓴다.
 * 어떤 값을 골라도, 건너뛰어도 기능은 모두 같다. 아무것도 막지 않는다.
 */
@Service
public class WorkspaceProfileService {

    /** 고를 수 있는 값. null 은 "정하지 않음". */
    static final Set<String> PURPOSES = Set.of("GROUP", "SERVICE", "NEWSLETTER");

    private final WorkspaceProfileRepository profiles;
    private final WorkspaceContext ctx;

    public WorkspaceProfileService(WorkspaceProfileRepository profiles, WorkspaceContext ctx) {
        this.profiles = profiles;
        this.ctx = ctx;
    }

    /** 멤버 누구나 본다 — 대시보드의 시작 안내가 읽는다. */
    public WorkspaceProfileView current() {
        return profiles.find(ctx.currentWorkspaceId());
    }

    /** 용도 저장 (ADMIN). null·빈 값은 "정하지 않음"으로 저장한다(다시 묻지 않는다). */
    public WorkspaceProfileView update(String purpose) {
        if (!ctx.isAdmin()) {
            throw new ForbiddenException("workspace admin role required");
        }
        String value = purpose == null || purpose.isBlank() ? null : purpose.trim().toUpperCase();
        if (value != null && !PURPOSES.contains(value)) {
            throw new IllegalArgumentException("알 수 없는 용도입니다: " + purpose);
        }
        profiles.save(ctx.currentWorkspaceId(), value);
        return current();
    }
}
