package io.github.ahrimjang.mail.common;

/**
 * 워크스페이스의 광고성 정보 표기 설정 — 조회 응답이자 저장 요청.
 *
 * @param adDefault     새 캠페인에서 "광고성 정보"를 기본으로 선택해 둘지
 * @param senderName    광고 메일 본문에 표시할 전송자 명칭
 * @param senderContact 전송자 연락처
 */
public record AdSettingsView(boolean adDefault, String senderName, String senderContact) {
}
