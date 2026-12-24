package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.common.WorkspaceProfileView;

/** 워크스페이스 주 용도 저장소 포트. */
public interface WorkspaceProfileRepository {

    /** 용도와 시작 안내용 준비 상태를 한 번에 읽는다. */
    WorkspaceProfileView find(Long workspaceId);

    /** 용도를 저장한다(upsert) — null 은 "정하지 않음". */
    void save(Long workspaceId, String purpose);
}
