package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.FeatureInterestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * 준비 여부를 살펴보는 기능의 알림 신청(예: 변경 내역 페이지). 만든다고 약속하는 신청이 아니라
 * "나오면 한 번 알려 달라"는 명단이다. 로그인 없이 열린 경로라 아는 기능 이름만 받고,
 * 주소 형식·일회용 도메인을 거르고, 명단이 {@value #MAX_ENTRIES}건을 넘으면 더 받지 않는다.
 * 접속 주소는 저장하지 않는다. 안내 메일은 자동으로 보내지 않는다.
 */
@Service
public class FeatureInterestService {

    private static final Logger log = LoggerFactory.getLogger(FeatureInterestService.class);

    static final int MAX_ENTRIES = 5_000;
    static final int MAX_NOTE = 300;
    private static final Set<String> FEATURES = Set.of("CHANGELOG");

    private final FeatureInterestRepository interests;

    public FeatureInterestService(FeatureInterestRepository interests) {
        this.interests = interests;
    }

    /** 신청을 남긴다. 같은 주소가 다시 오면 한 건으로 남고 false(오류가 아니다). */
    public boolean request(String feature, String rawEmail, String note, String ref) {
        if (feature == null || !FEATURES.contains(feature)) {
            throw new IllegalArgumentException("알 수 없는 신청입니다.");
        }
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new IllegalArgumentException("이메일 주소를 입력해주세요.");
        }
        String email = User.normalizeEmail(rawEmail);
        if (email.length() > 320 || !EmailAddressValidator.isSendable(email)) {
            throw new IllegalArgumentException("이메일 주소를 다시 확인해주세요.");
        }
        if (DisposableEmailDomains.isDisposable(email)) {
            throw new IllegalArgumentException("일회용 이메일 주소로는 신청할 수 없어요.");
        }
        // 한 줄 자유 입력 — 줄바꿈을 빈칸으로 바꾸고 길이를 자른다
        String cleanNote = note == null ? null : note.replaceAll("\\s+", " ").trim();
        if (cleanNote != null && cleanNote.isEmpty()) {
            cleanNote = null;
        }
        if (cleanNote != null && cleanNote.length() > MAX_NOTE) {
            cleanNote = cleanNote.substring(0, MAX_NOTE);
        }
        String cleanRef = ref != null && SignupRefService.REF.matcher(ref).matches() ? ref : null;
        if (interests.count() >= MAX_ENTRIES) {
            throw new IllegalStateException("신청이 많아 지금은 더 받지 못하고 있어요. 나중에 다시 시도해주세요.");
        }
        boolean created = interests.add(new FeatureInterestRepository.Entry(feature, email, cleanNote, cleanRef, null));
        if (created) {
            log.info("기능 알림 신청 접수: feature={} (누적 {}건)", feature, interests.count());
        }
        return created;
    }
}
