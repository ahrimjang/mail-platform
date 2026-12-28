package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.core.domain.User;
import io.github.ahrimjang.mail.core.port.PaidInterestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * 유료 요금제 공개 전 알림 신청. {@code app.billing.paid-plans-open} 이 꺼져 있는 동안
 * 요금제·관리 화면의 결제 버튼 자리에 놓이는 신청을 받는다 — 유료 요금제가 열리는 날 한 번 안내하기 위한 명단이다.
 *
 * <p>로그인 없이도 열린 경로라 물량을 스스로 묶는다: 주소 형식·일회용 도메인을 거르고,
 * 명단이 {@value #MAX_ENTRIES}건을 넘으면 더 받지 않는다. 접속 주소는 저장하지 않는다.
 * 안내 메일은 자동으로 보내지 않는다.
 */
@Service
public class PaidPlanInterestService {

    private static final Logger log = LoggerFactory.getLogger(PaidPlanInterestService.class);

    static final int MAX_ENTRIES = 5_000;
    private static final Set<String> PLANS = Set.of("STANDARD", "PRO", "MORE");
    private static final Set<String> SOURCES = Set.of("PRICING", "SETTINGS", "LIMIT");
    /** 예상 발송량의 상한 — 그 이상은 입력 실수로 보고 버린다. */
    private static final int MAX_EXPECTED = 100_000_000;

    private final PaidInterestRepository interests;
    private final boolean paidPlansOpen;

    public PaidPlanInterestService(PaidInterestRepository interests,
                                   @Value("${app.billing.paid-plans-open:false}") boolean paidPlansOpen) {
        this.interests = interests;
        this.paidPlansOpen = paidPlansOpen;
    }

    public boolean isPaidPlansOpen() {
        return paidPlansOpen;
    }

    /**
     * 신청을 남긴다. 같은 주소가 다시 오면 한 건으로 남고 false 를 돌려준다(오류가 아니다).
     *
     * @param workspaceId 로그인 상태에서 신청했을 때만(아니면 null)
     */
    public boolean request(String rawEmail, String plan, Integer expectedMonthlySends, String source,
                           String ref, Long workspaceId) {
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
        if (plan == null || !PLANS.contains(plan)) {
            throw new IllegalArgumentException("관심 있는 요금제를 골라주세요.");
        }
        String where = source != null && SOURCES.contains(source) ? source : "PRICING";
        Integer expected = expectedMonthlySends != null && expectedMonthlySends > 0
                && expectedMonthlySends <= MAX_EXPECTED ? expectedMonthlySends : null;
        String cleanRef = ref != null && SignupRefService.REF.matcher(ref).matches() ? ref : null;
        if (paidPlansOpen) {
            throw new IllegalStateException("유료 요금제가 열려 있어요. 요금제 화면에서 바로 올릴 수 있어요.");
        }
        if (interests.count() >= MAX_ENTRIES) {
            throw new IllegalStateException("신청이 많아 지금은 더 받지 못하고 있어요. 나중에 다시 시도해주세요.");
        }
        boolean created = interests.add(new PaidInterestRepository.Entry(
                email, plan, expected, workspaceId, where, cleanRef, null));
        if (created) {
            log.info("유료 요금제 알림 신청 접수: plan={} source={} (누적 {}건)", plan, where, interests.count());
        }
        return created;
    }
}
