package io.github.ahrimjang.mail.core.port;

/** 가입 유입 경로 저장소 포트. */
public interface SignupRefRepository {

    /**
     * 이 이메일 계정의 워크스페이스가 <b>방금 만들어진 것일 때만</b> 유입 경로를 남긴다.
     * 이미 값이 있거나 예전에 만든 워크스페이스면 아무 일도 하지 않는다 —
     * 기존 계정의 로그인(구글 로그인 포함)이 경로를 덮어쓰지 못하게 한다.
     */
    void recordForNewWorkspace(String email, String ref);
}
