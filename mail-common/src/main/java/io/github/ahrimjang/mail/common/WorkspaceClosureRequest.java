package io.github.ahrimjang.mail.common;

/**
 * 탈퇴 신청 — 실수 방지를 위해 워크스페이스 이름을 그대로 입력받는다.
 *
 * @param confirmName         워크스페이스 이름
 * @param acknowledgeNoRefund 정기 결제 중일 때 "남은 이용 기간은 환불되지 않는다"는 안내를 확인했는가
 */
public record WorkspaceClosureRequest(String confirmName, Boolean acknowledgeNoRefund) {
    public WorkspaceClosureRequest(String confirmName) {
        this(confirmName, null);
    }
}
