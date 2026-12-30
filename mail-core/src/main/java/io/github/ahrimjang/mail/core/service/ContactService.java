package io.github.ahrimjang.mail.core.service;

import io.github.ahrimjang.mail.common.ContactPageView;
import io.github.ahrimjang.mail.common.ContactRequest;
import io.github.ahrimjang.mail.common.ContactView;
import io.github.ahrimjang.mail.common.ImportResult;
import io.github.ahrimjang.mail.common.UpdateContactRequest;
import io.github.ahrimjang.mail.core.domain.Contact;
import io.github.ahrimjang.mail.core.port.WorkspaceContext;
import io.github.ahrimjang.mail.core.port.ContactListRepository;
import io.github.ahrimjang.mail.core.port.ContactRepository;
import io.github.ahrimjang.mail.core.port.ListUnsubscribeRepository;
import io.github.ahrimjang.mail.core.port.SuppressionRepository;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * Use cases for managing contacts, including bulk CSV import.
 *
 * <p>Contacts carry no status — whether an address may be mailed is decided
 * solely by the suppression list at dispatch time. Import is idempotent per
 * email: existing addresses are skipped (but still added to the target list).
 */
@Service
public class ContactService {

    private final ContactRepository contacts;
    private final ContactListRepository lists;
    private final SuppressionRepository suppressions;
    private final ListUnsubscribeRepository listUnsubscribes;
    private final ContactEngagementService engagement;

    /** Who is acting, for which tenant — resolved by the API adapter per request. */
    private final WorkspaceContext ctx;

    private final PlanLimits planLimits;

    public ContactService(ContactRepository contacts, ContactListRepository lists,
                          SuppressionRepository suppressions,
                          ListUnsubscribeRepository listUnsubscribes,
                          ContactEngagementService engagement,
                          WorkspaceContext ctx, PlanLimits planLimits) {
        this.ctx = ctx;
        this.contacts = contacts;
        this.lists = lists;
        this.suppressions = suppressions;
        this.listUnsubscribes = listUnsubscribes;
        this.engagement = engagement;
        this.planLimits = planLimits;
    }

    public ContactView create(ContactRequest request) {
        String email = request.email() == null ? "" : request.email().trim();
        // CSV 가져오기와 같은 판정을 한 명씩 추가할 때도 건다 — 오타 주소가 조용히 들어가면
        // 첫 발송에서 반송으로 돌아오고, 반송은 사후에 되돌릴 수 없다.
        EmailAddressValidator.Verdict verdict = EmailAddressValidator.check(email);
        if (verdict != EmailAddressValidator.Verdict.OK) {
            String suggestion = EmailAddressValidator.suggestionFor(email);
            throw new IllegalArgumentException(suggestion == null
                    ? reasonOf(verdict) + "."
                    : reasonOf(verdict) + ". 혹시 " + suggestion + " 인가요?");
        }
        if (contacts.existsByWorkspaceAndEmail(ctx.currentWorkspaceId(), email)) {
            throw new IllegalStateException("이미 등록된 주소예요: " + email);
        }
        planLimits.assertContactsAddable(ctx.currentWorkspaceId(), 1);
        Contact contact = Contact.of(email, request.firstName(), request.lastName(), request.attributes());
        contact.setWorkspaceId(ctx.currentWorkspaceId());
        // Consent provenance: an operator typed this address in by hand.
        contact.setConsentSource("MANUAL");
        contact.setConsentedAt(java.time.Instant.now());
        return toView(contacts.save(contact));
    }

    public List<ContactView> list() {
        return contacts.findByWorkspace(ctx.currentWorkspaceId()).stream()
                .map(this::toView)
                .toList();
    }

    /**
     * One page of the recipients table, filtered in the database and enriched
     * with three batch queries (memberships, opt-outs, suppression) — never a
     * per-row round trip. {@code subscribed}: null = all, true = active only,
     * false = suppressed only. When an engagement floor is set the ranked
     * match from {@link ContactEngagementService} drives the page instead
     * (rates are computed, not materialized, so this path is in-memory).
     */
    public ContactPageView page(String q, Long listId, Boolean subscribed,
                                Integer minOpenPercent, Integer minClickPercent,
                                int offset, int limit) {
        return page(q, listId, subscribed, minOpenPercent, minClickPercent, false, offset, limit);
    }

    /** 광고성 정보 수신 동의는 받은 날부터 2년마다 다시 확인해야 한다. */
    static final int CONSENT_VALID_YEARS = 2;
    /** 2년이 되기 이만큼 전부터 "곧 확인이 필요한" 연락처로 본다. */
    static final int CONSENT_RENEWAL_NOTICE_DAYS = 60;
    private static final int CONSENT_EXPORT_LIMIT = 50_000;
    private static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");

    /** 이 시각보다 앞서 동의한 연락처는 2년이 지났거나 60일 안에 2년이 된다. */
    static java.time.Instant consentRenewalCutoff(java.time.Instant now) {
        return now.atZone(KST).minusYears(CONSENT_VALID_YEARS).plusDays(CONSENT_RENEWAL_NOTICE_DAYS).toInstant();
    }

    /**
     * {@code consentRenewalDue} 가 참이면 수신 동의일부터 2년이 지났거나 곧 되는 연락처만 남긴다
     * (동의 기록이 없는 연락처는 날짜를 알 수 없어 빠진다).
     */
    public ContactPageView page(String q, Long listId, Boolean subscribed,
                                Integer minOpenPercent, Integer minClickPercent,
                                boolean consentRenewalDue, int offset, int limit) {
        Long workspaceId = ctx.currentWorkspaceId();
        java.time.Instant consentedBefore = consentRenewalDue ? consentRenewalCutoff(java.time.Instant.now()) : null;
        int safeLimit = Math.max(1, Math.min(100, limit));
        int safeOffset = Math.max(0, offset);
        // The search treats "suppressed only" as subscribed=false and vice versa.
        Boolean suppressedFilter = subscribed == null ? null : !subscribed;

        List<Contact> pageRows;
        long total;
        boolean engaged = (minOpenPercent != null && minOpenPercent > 0)
                || (minClickPercent != null && minClickPercent > 0);
        if (!engaged) {
            pageRows = contacts.search(workspaceId, q, listId, suppressedFilter, consentedBefore, safeOffset, safeLimit);
            total = contacts.countSearch(workspaceId, q, listId, suppressedFilter, consentedBefore);
        } else {
            // Engagement mode: rates come from aggregates, so the ranked match is
            // computed first and the remaining filters narrow it in memory.
            String needle = q == null ? "" : q.trim().toLowerCase();
            List<Long> matchedIds = engagement.engagement(
                            1,
                            minOpenPercent == null ? 0 : minOpenPercent,
                            minClickPercent == null ? 0 : minClickPercent,
                            listId).stream()
                    .filter(v -> needle.isEmpty()
                            || v.email().toLowerCase().contains(needle)
                            || ((v.lastName() == null ? "" : v.lastName())
                                    + (v.firstName() == null ? "" : v.firstName())).toLowerCase().contains(needle))
                    .map(io.github.ahrimjang.mail.common.ContactEngagementView::contactId)
                    .toList();
            List<Contact> matched = matchedIds.stream()
                    .map(contacts::findById)
                    .flatMap(Optional::stream)
                    .toList();
            if (suppressedFilter != null) {
                java.util.Set<String> suppressedEmails = new java.util.HashSet<>(suppressions.findSuppressedEmails(
                        workspaceId, matched.stream().map(Contact::getEmail).toList()));
                boolean keepSuppressed = suppressedFilter;
                matched = matched.stream()
                        .filter(c -> suppressedEmails.contains(c.getEmail()) == keepSuppressed)
                        .toList();
            }
            if (consentedBefore != null) {
                matched = matched.stream()
                        .filter(c -> c.getConsentedAt() != null && c.getConsentedAt().isBefore(consentedBefore))
                        .toList();
            }
            total = matched.size();
            pageRows = matched.stream().skip(safeOffset).limit(safeLimit).toList();
        }

        return new ContactPageView(enrich(workspaceId, pageRows), total);
    }

    /**
     * 수신 동의 재확인 대상 CSV — 동의일부터 2년이 지났거나 60일 안에 2년이 되는 연락처.
     * 재확인 메일을 보내지는 않는다(받는 사람에게 메일이 나가는 일은 발송자가 정한다).
     */
    public String exportConsentRenewalCsv() {
        Long workspaceId = ctx.currentWorkspaceId();
        java.time.Instant now = java.time.Instant.now();
        StringBuilder csv = new StringBuilder("이메일,성,이름,동의 경로,동의일,2년이 되는 날,상태\n");
        for (Contact c : contacts.search(workspaceId, null, null, null, consentRenewalCutoff(now), 0, CONSENT_EXPORT_LIMIT)) {
            java.time.ZonedDateTime consented = c.getConsentedAt().atZone(KST);
            java.time.ZonedDateTime due = consented.plusYears(CONSENT_VALID_YEARS);
            csv.append(csvCell(c.getEmail())).append(',')
                    .append(csvCell(c.getLastName())).append(',')
                    .append(csvCell(c.getFirstName())).append(',')
                    .append(csvCell(c.getConsentSource())).append(',')
                    .append(csvCell(consented.toLocalDate())).append(',')
                    .append(csvCell(due.toLocalDate())).append(',')
                    .append(csvCell(due.toInstant().isAfter(now) ? "곧 2년" : "2년 경과")).append('\n');
        }
        return csv.toString();
    }

    /** CSV 한 칸 — 따옴표로 감싸고, 스프레드시트가 수식으로 읽지 않게 위험한 첫 글자를 막는다. */
    private static String csvCell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    /** Three batch lookups turn a page of contacts into ready-to-render rows. */
    private List<ContactPageView.ContactRowView> enrich(Long workspaceId, List<Contact> pageRows) {
        List<Long> ids = pageRows.stream().map(Contact::getId).toList();
        Map<Long, List<Long>> memberships = new HashMap<>();
        lists.findMembershipsByContactIds(ids)
                .forEach(m -> memberships.computeIfAbsent(m.contactId(), k -> new java.util.ArrayList<>()).add(m.listId()));
        Map<Long, List<Long>> optOuts = new HashMap<>();
        listUnsubscribes.findByContactIds(ids)
                .forEach(u -> optOuts.computeIfAbsent(u.contactId(), k -> new java.util.ArrayList<>()).add(u.listId()));
        java.util.Set<String> suppressed = new java.util.HashSet<>(suppressions.findSuppressedEmails(
                workspaceId, pageRows.stream().map(Contact::getEmail).toList()));

        return pageRows.stream()
                .map(c -> new ContactPageView.ContactRowView(
                        c.getId(), c.getEmail(), c.getFirstName(), c.getLastName(),
                        c.getCreatedAt(), c.getConsentSource(), c.getConsentedAt(),
                        suppressed.contains(c.getEmail()),
                        memberships.getOrDefault(c.getId(), List.of()),
                        optOuts.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    /** Rename only — the email is the contact's identity and other systems key on it. */
    public ContactView update(Long id, UpdateContactRequest request) {
        Contact contact = contacts.findById(id)
                .filter(this::owned)
                .orElseThrow(() -> new NoSuchElementException("contact not found: " + id));
        contact.setFirstName(blankToNull(request.firstName()));
        contact.setLastName(blankToNull(request.lastName()));
        return toView(contacts.save(contact));
    }

    public void delete(Long id) {
        Contact contact = contacts.findById(id)
                .filter(this::owned)
                .orElseThrow(() -> new NoSuchElementException("contact not found: " + id));
        contacts.deleteById(contact.getId());
    }

    /**
     * Import contacts from CSV text ({@code email,firstName,lastName} per line).
     * Lines without a valid email are skipped; already-known emails are skipped
     * but still added to {@code listId} when given.
     */
    public ImportResult importCsv(String csv, Long listId) {
        Long workspaceId = ctx.currentWorkspaceId();
        if (listId != null) {
            lists.findById(listId)
                    .filter(l -> workspaceId.equals(l.getWorkspaceId()))
                    .orElseThrow(() -> new NoSuchElementException("list not found: " + listId));
        }
        int imported = 0;
        int skipped = 0;
        int rejected = 0;
        // 거부 사례는 앞 10건만 — 사용자가 명단을 고칠 단서로 충분하고 응답이 커지지 않는다
        List<ImportResult.RejectedRow> samples = new java.util.ArrayList<>();
        // 플랜의 연락처 한도를 임포트 예산으로 — 기존 주소 갱신은 예산을 안 쓰고,
        // 신규 생성이 예산을 소진하면 그 지점에서 중단한다(지금까지 추가분은 유지).
        Long capacity = planLimits.remainingContactCapacity(workspaceId);
        boolean firstLine = true;
        for (String line : csv.split("\\r?\\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split(",", 3);
            String email = parts[0].trim();
            // 첫 줄이 제목 줄(email,firstName,lastName)이면 조용히 건너뛴다 — 안내문이 권하는
            // 형식 그대로 붙여넣었는데 "1건 거부"가 뜨면 사용자는 뭘 잘못했는지 모른다.
            if (firstLine) {
                firstLine = false;
                if (isHeaderCell(email)) {
                    continue;
                }
            }
            // 배달 불가가 확실한 주소는 발송 전에 거른다 — 바운스는 사후 복구가 안 된다
            EmailAddressValidator.Verdict verdict = EmailAddressValidator.check(email);
            if (verdict != EmailAddressValidator.Verdict.OK) {
                rejected++;
                if (samples.size() < 10) {
                    samples.add(new ImportResult.RejectedRow(email, reasonOf(verdict),
                            EmailAddressValidator.suggestionFor(email)));
                }
                continue;
            }
            Optional<Contact> existing = contacts.findByWorkspaceAndEmail(workspaceId, email);
            if (existing.isEmpty() && capacity != null && imported >= capacity) {
                throw new PlanLimitExceededException(String.format(
                        "연락처 한도에 도달해 가져오기를 중단했습니다. %d명은 추가됐어요 — 나머지는 플랜을 올린 뒤 다시 가져오세요.",
                        imported));
            }
            Contact contact = existing.orElseGet(() -> {
                Contact fresh = Contact.of(
                        email,
                        parts.length > 1 ? parts[1].trim() : null,
                        parts.length > 2 ? parts[2].trim() : null,
                        new HashMap<>());
                fresh.setWorkspaceId(workspaceId);
                // Consent provenance: this address arrived through a bulk import.
                fresh.setConsentSource("CSV_IMPORT");
                fresh.setConsentedAt(java.time.Instant.now());
                return contacts.save(fresh);
            });
            if (existing.isPresent()) {
                skipped++;
            } else {
                imported++;
            }
            if (listId != null) {
                lists.addMember(listId, contact.getId());
            }
        }
        return new ImportResult(imported, skipped, rejected, List.copyOf(samples));
    }

    /** CSV 첫 칸이 주소가 아니라 열 이름인가 — '@' 없이 흔한 제목어면 제목 줄로 본다. */
    private static boolean isHeaderCell(String cell) {
        if (cell.contains("@")) {
            return false;
        }
        String c = cell.replace("\"", "").trim().toLowerCase(java.util.Locale.ROOT);
        return c.equals("email") || c.equals("e-mail") || c.equals("mail") || c.equals("이메일")
                || c.equals("email_address") || c.equals("emailaddress") || c.equals("주소");
    }

    private static String reasonOf(EmailAddressValidator.Verdict verdict) {
        return switch (verdict) {
            case MALFORMED -> "주소 형식이 올바르지 않아요";
            case INVALID_DOMAIN -> "테스트·예시 도메인이라 배달되지 않아요";
            case LIKELY_TYPO -> "도메인 오타로 보여요";
            case OK -> "";
        };
    }

    private boolean owned(Contact c) {
        return ctx.currentWorkspaceId().equals(c.getWorkspaceId());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private ContactView toView(Contact contact) {
        return new ContactView(
                contact.getId(),
                contact.getEmail(),
                contact.getFirstName(),
                contact.getLastName(),
                contact.getAttributes(),
                contact.getCreatedAt(),
                contact.getConsentSource(),
                contact.getConsentedAt()
        );
    }
}
