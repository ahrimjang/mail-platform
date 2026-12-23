package io.github.ahrimjang.mail.common;

/**
 * 워크스페이스의 광고성 정보 표기 설정 — 조회 응답이자 저장 요청.
 *
 * @param adDefault          새 캠페인에서 "광고성 정보"를 기본으로 선택해 둘지
 * @param senderName         광고 메일 본문에 표시할 전송자 명칭
 * @param senderEmail        전송자 전자우편주소
 * @param senderPhone        전송자 전화번호
 * @param senderAddress      전송자 주소
 * @param senderInfoComplete 네 항목이 모두 채워졌는가(응답 전용 — 광고성 캠페인 등록 가능 여부)
 */
public record AdSettingsView(boolean adDefault, String senderName, String senderEmail, String senderPhone,
                             String senderAddress, boolean senderInfoComplete) {
}
