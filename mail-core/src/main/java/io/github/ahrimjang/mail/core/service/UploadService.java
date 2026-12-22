package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.FileStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Use case for uploading template image assets.
 *
 * <p>Validates type/size, delegates persistence to the {@link FileStorage}
 * port, and returns the public URL. The URL is absolute (built on
 * {@code app.base-url}) because email clients fetch images from the recipient's
 * side — a relative path would dead-end outside the app.
 */
@Service
public class UploadService {

    /** 상한 5MB — 대표 이미지는 충분히 담고, 디스크 걱정은 없는 크기(초기 운영용 가드레일). */
    static final int MAX_BYTES = 5 * 1024 * 1024;

    private static final Map<String, String> EXTENSION_BY_TYPE = Map.of(
            "image/png", "png",
            "image/jpeg", "jpg",
            "image/gif", "gif",
            "image/webp", "webp");

    /**
     * 워크스페이스별 업로드 총량 한도(플랜별, 바이트). 디스크는 전 테넌트가 함께 쓰는 하나뿐이라
     * 한 곳이 다 채우지 못하게 한다. 목록에 없는 플랜(엔터프라이즈)은 한도가 없다.
     */
    static final Map<io.github.ahrimjang.mail.core.domain.Plan, Long> QUOTA_BYTES = Map.of(
            io.github.ahrimjang.mail.core.domain.Plan.STARTER, 50L * 1024 * 1024,
            io.github.ahrimjang.mail.core.domain.Plan.STANDARD, 300L * 1024 * 1024,
            io.github.ahrimjang.mail.core.domain.Plan.PRO, 1024L * 1024 * 1024);

    private final FileStorage storage;
    private final String baseUrl;
    private final io.github.ahrimjang.mail.core.port.UploadLedgerRepository ledger;
    private final PlanLimits planLimits;
    private final io.github.ahrimjang.mail.core.port.WorkspaceContext ctx;

    public UploadService(FileStorage storage,
                         @Value("${app.base-url:http://localhost:8080}") String baseUrl,
                         io.github.ahrimjang.mail.core.port.UploadLedgerRepository ledger,
                         PlanLimits planLimits,
                         io.github.ahrimjang.mail.core.port.WorkspaceContext ctx) {
        this.storage = storage;
        this.baseUrl = baseUrl;
        this.ledger = ledger;
        this.planLimits = planLimits;
        this.ctx = ctx;
    }

    /**
     * Store one image and return its public URL.
     *
     * @throws IllegalArgumentException on unsupported type or oversize content
     */
    public String storeImage(String contentType, byte[] content) {
        String extension = EXTENSION_BY_TYPE.get(contentType == null ? "" : contentType.toLowerCase());
        if (extension == null) {
            throw new IllegalArgumentException("unsupported image type: " + contentType
                    + " (allowed: " + String.join(", ", EXTENSION_BY_TYPE.keySet()) + ")");
        }
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("file is empty");
        }
        if (content.length > MAX_BYTES) {
            throw new IllegalArgumentException("file too large: " + content.length + " bytes (max " + MAX_BYTES + ")");
        }
        // 워크스페이스 용량 한도 — 저장 전에 본다(넘으면 파일을 쓰지 않는다)
        Long workspaceId = ctx.currentWorkspaceId();
        io.github.ahrimjang.mail.core.domain.Plan plan = planLimits.planOf(workspaceId);
        Long quota = plan == null ? null : QUOTA_BYTES.get(plan);
        if (quota != null) {
            long used = ledger.totalBytes(workspaceId);
            if (used + content.length > quota) {
                throw new PlanLimitExceededException(String.format(
                        "이미지 저장 용량 한도(%,dMB)를 넘어요 — 지금 %,dMB 사용 중입니다. 플랜을 올리면 한도가 늘어납니다.",
                        quota / (1024 * 1024), used / (1024 * 1024)));
            }
        }
        String storedName = storage.store(extension, content);
        ledger.record(workspaceId, storedName, content.length);
        return baseUrl + "/uploads/" + storedName;
    }
}
