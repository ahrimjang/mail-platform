package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.port.FileStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UploadServiceTest {

    private static final String BASE_URL = "http://localhost:8080";

    @Mock
    private FileStorage storage;
    @Mock
    private io.github.ahrimjang.mail.core.port.UploadLedgerRepository ledger;
    @Mock
    private PlanLimits planLimits;
    @Mock
    private io.github.ahrimjang.mail.core.port.WorkspaceContext ctx;

    @org.junit.jupiter.api.BeforeEach
    void stubWorkspace() {
        org.mockito.Mockito.lenient().when(ctx.currentWorkspaceId()).thenReturn(7L);
        org.mockito.Mockito.lenient().when(planLimits.planOf(7L)).thenReturn(io.github.ahrimjang.mail.core.domain.Plan.STARTER);
    }

    private UploadService service() {
        return new UploadService(storage, BASE_URL, ledger, planLimits, ctx);
    }

    @Test
    void storeImage_returnsPublicUrlUnderUploads() {
        when(storage.store(eq("png"), any())).thenReturn("abc.png");

        String url = service().storeImage("image/png", new byte[]{1, 2, 3});

        assertThat(url).isEqualTo(BASE_URL + "/uploads/abc.png");
    }

    @Test
    void storeImage_mapsJpegToJpgExtension() {
        when(storage.store(eq("jpg"), any())).thenReturn("x.jpg");

        assertThat(service().storeImage("image/jpeg", new byte[]{1}))
                .endsWith("/uploads/x.jpg");
    }

    @Test
    void storeImage_rejectsUnsupportedType() {
        assertThatThrownBy(() -> service().storeImage("image/svg+xml", new byte[]{1}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unsupported image type");
        assertThatThrownBy(() -> service().storeImage(null, new byte[]{1}))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(storage);
    }

    @Test
    void storeImage_rejectsEmptyAndOversizeContent() {
        assertThatThrownBy(() -> service().storeImage("image/png", new byte[0]))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("empty");
        assertThatThrownBy(() -> service().storeImage("image/png", new byte[UploadService.MAX_BYTES + 1]))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("too large");
        verifyNoInteractions(storage);
    }

    // ── 워크스페이스 용량 한도 ─────────────────────────────────────────────

    @Test
    void anUpload_isRecordedInTheWorkspaceLedger() {
        when(storage.store(eq("png"), any())).thenReturn("abc.png");

        service().storeImage("image/png", new byte[]{1, 2, 3});

        org.mockito.Mockito.verify(ledger).record(7L, "abc.png", 3L);
    }

    @Test
    void whenTheWorkspaceQuotaWouldBeExceeded_nothingIsStored() {
        // 스타터 50MB — 이미 꽉 찬 상태에서 1바이트라도 더는 받지 않는다
        when(ledger.totalBytes(7L)).thenReturn(50L * 1024 * 1024);

        assertThatThrownBy(() -> service().storeImage("image/png", new byte[]{1}))
                .isInstanceOf(PlanLimitExceededException.class)
                .hasMessageContaining("50MB");
        verifyNoInteractions(storage);
    }

    @Test
    void plansWithoutAQuota_areNotLimited() {
        when(planLimits.planOf(7L)).thenReturn(io.github.ahrimjang.mail.core.domain.Plan.ENTERPRISE);
        when(storage.store(eq("png"), any())).thenReturn("abc.png");

        service().storeImage("image/png", new byte[]{1});

        org.mockito.Mockito.verify(ledger, org.mockito.Mockito.never()).totalBytes(any());
    }
}
