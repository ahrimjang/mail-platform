package io.github.ahrimjang.mail.common;

import java.util.List;

/**
 * 관리 화면의 API 키 목록.
 *
 * @param limit            워크스페이스당 만들 수 있는 키 수
 * @param sendScopeEnabled 발송 권한을 줄 수 있는가(플랫폼 설정 — 꺼져 있으면 화면이 선택지를 숨긴다)
 */
public record ApiKeyListView(List<ApiKeyView> keys, int limit, boolean sendScopeEnabled) {
}
