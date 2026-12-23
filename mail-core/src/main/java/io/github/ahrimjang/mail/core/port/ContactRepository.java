package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.core.domain.Contact;

import java.util.List;
import java.util.Optional;

/**
 * Persistence port for contacts. Implemented by an infra adapter.
 */
public interface ContactRepository {

    Contact save(Contact contact);

    Optional<Contact> findById(Long id);

    Optional<Contact> findByWorkspaceAndEmail(Long workspaceId, String email);

    boolean existsByWorkspaceAndEmail(Long workspaceId, String email);

    List<Contact> findByWorkspace(Long workspaceId);

    /**
     * One page of a workspace's contacts, filtered in the database: {@code q}
     * matches email/name (null = all), {@code listId} keeps members of that
     * list, {@code suppressed} keeps (true) or drops (false) suppressed
     * addresses (null = both). {@code consentedBefore} 가 있으면 수신 동의일이 그 시각보다
     * 앞선 연락처만 남긴다(동의 기록이 없는 행은 빠진다, null = 조건 없음). Ordered by id.
     */
    List<Contact> search(Long workspaceId, String q, Long listId, Boolean suppressed,
                         java.time.Instant consentedBefore, int offset, int limit);

    /** Row count the same search would produce without paging. */
    long countSearch(Long workspaceId, String q, Long listId, Boolean suppressed, java.time.Instant consentedBefore);

    /** Total number of contacts (dashboard audience size). */
    long countByWorkspace(Long workspaceId);

    /** All contacts that are members of the given list, ordered by id. */
    List<Contact> findByListId(Long listId);

    /**
     * Keyset page of a list's still-subscribed contacts (list opt-outs excluded)
     * with id > afterId, ordered by id, at most {@code limit} — streams large
     * lists without loading all. Fan-out reads this, so an opted-out contact is
     * excluded at send time even though their membership row remains.
     */
    List<Contact> findSubscribedByListIdAfter(Long listId, Long afterId, int limit);

    /** Number of contacts in a list (cheap size check without loading members). */
    long countByListId(Long listId);

    void deleteById(Long id);
}
