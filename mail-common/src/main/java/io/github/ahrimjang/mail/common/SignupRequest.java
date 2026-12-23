package io.github.ahrimjang.mail.common;

/**
 * Request to register a new user account.
 *
 * @param email       login email; must be unique across accounts
 * @param password    raw password; hashed before persistence
 * @param displayName human-friendly name shown in the UI
 */
public record SignupRequest(
        String email,
        String password,
        String displayName,
        String companyName,
        String ref           // 가입 유입 경로(공개 페이지의 ?ref= 값) — 없으면 null
) {
    /** ref 도입 이전 시그니처 호환. */
    public SignupRequest(String email, String password, String displayName, String companyName) {
        this(email, password, displayName, companyName, null);
    }
}
