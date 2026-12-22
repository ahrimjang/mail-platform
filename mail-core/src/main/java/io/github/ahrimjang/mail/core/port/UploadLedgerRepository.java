package io.github.ahrimjang.mail.core.port;

/** 업로드 장부 — 워크스페이스별 사용 용량의 근거. */
public interface UploadLedgerRepository {

    /** 이 워크스페이스가 올린 파일의 총 바이트. */
    long totalBytes(Long workspaceId);

    void record(Long workspaceId, String storedName, long bytes);
}
