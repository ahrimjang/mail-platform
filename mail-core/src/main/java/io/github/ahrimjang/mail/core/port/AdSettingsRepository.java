package io.github.ahrimjang.mail.core.port;

import java.util.Optional;

/** 워크스페이스별 광고성 정보 표기 설정 저장소 포트. */
public interface AdSettingsRepository {

    Optional<Settings> find(Long workspaceId);

    void save(Long workspaceId, Settings settings);

    record Settings(boolean adDefault, String senderName, String senderEmail, String senderPhone,
                    String senderAddress) {

        public static final Settings NONE = new Settings(false, null, null, null, null);

        /** 전송자 명칭·전자우편주소·전화번호·주소가 모두 있는가 — 광고 메일을 보내려면 넷 다 필요하다. */
        public boolean hasSenderInfo() {
            return present(senderName) && present(senderEmail) && present(senderPhone) && present(senderAddress);
        }

        private static boolean present(String s) {
            return s != null && !s.isBlank();
        }
    }
}
