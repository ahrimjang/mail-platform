package io.github.ahrimjang.mail.common;

/**
 * 워크스페이스의 주 용도와, 용도별 시작 안내가 쓰는 준비 상태.
 *
 * @param asked        용도 질문에 답했거나 건너뛰었는가 — false 면 대시보드가 한 번 묻는다
 * @param purpose      GROUP(모임·단체 공지) | SERVICE(내 서비스 소식) | NEWSLETTER(뉴스레터) | null(정하지 않음)
 * @param apiKeyIssued 구독 API 키를 발급했는가
 * @param listCount    리스트 수
 * @param doubleOptIn  구독 확인 메일(이중 동의)을 켰는가
 */
public record WorkspaceProfileView(boolean asked, String purpose, boolean apiKeyIssued, long listCount,
                                   boolean doubleOptIn) {
}
