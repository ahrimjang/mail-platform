package io.github.ahrimjang.mail.core.port;

import java.util.Optional;

/** 워크스페이스별 광고성 정보 표기 설정 저장소 포트. */
public interface AdSettingsRepository {

    Optional<Settings> find(Long workspaceId);

    void save(Long workspaceId, Settings settings);

    record Settings(boolean adDefault, String senderName, String senderContact) {

        public static final Settings NONE = new Settings(false, null, null);

        /** 전송자 명칭과 연락처가 둘 다 있는가 — 광고 메일을 보내려면 필요하다. */
        public boolean hasSenderInfo() {
            return senderName != null && !senderName.isBlank()
                    && senderContact != null && !senderContact.isBlank();
        }
    }
}
