package com.artelier.api.user.repository;

import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository interface for managing {@link UserEmail} entities.
 * Handles persistence, uniqueness checks, association lookups, and account email management.
 *
 * <p>Most query methods are <strong>derived</strong> from their names by Spring
 * Data JPA, with a targeted JPQL {@code JOIN FETCH} query
 * ({@link #findByIdAndUserIdWithUser(UUID, UUID)}) used to fetch the email record
 * together with its owning {@link User} in a single query. This keeps the
 * repository portable across JPA providers and makes query intent explicit.</p>
 *
 * <p><strong>Normalization contract.</strong> Callers are expected to pass
 * email addresses in canonical form (trimmed, lower-cased with
 * {@link java.util.Locale#ROOT}), which is the form persisted by the service
 * layer. This repository does <em>not</em> normalize inputs; passing
 * {@code "User@Example.com"} when the stored value is
 * {@code "user@example.com"} will not match. The normalization is centralized
 * in {@code UserEmailService} so that all write and read paths agree.</p>
 *
 * <p><strong>Ownership-scoped lookups.</strong> Methods that take both an email
 * record id and a user id ({@link #findByIdAndUserId(UUID, UUID)} and
 * {@link #findByIdAndUserIdWithUser(UUID, UUID)}) are the preferred way to
 * mutate or read a specific email from an authenticated flow: a mismatched pair
 * returns {@link Optional#empty()} instead of exposing another user's record,
 * which prevents IDOR issues at the persistence layer.</p>
 *
 * @see UserEmail
 * @see com.artelier.api.user.service.UserEmailService
 */
@SuppressWarnings("unused")
public interface UserEmailRepository extends JpaRepository<UserEmail, UUID> {

    /**
     * Checks whether an email address already exists in the database.
     *
     * <p>Derived from the {@code existsByEmail} naming convention; translates to
     * a {@code SELECT COUNT(*) > 0} (or {@code EXISTS}) against the unique
     * column. Uniqueness is global across all users, regardless of verification
     * state, matching the {@code uk_user_emails_email} constraint on
     * {@link UserEmail}.</p>
     *
     * <p>The check is a best-effort pre-filter: a concurrent insert can still
     * win the race. Callers must therefore also handle
     * {@code DataIntegrityViolationException} on save, which is what the service
     * implementation does.</p>
     *
     * @param email the email address to check; must be in canonical form
     *              (trimmed, lower-cased) or the lookup may miss the record
     * @return {@code true} if the email is already registered; {@code false} otherwise
     */
    @SuppressWarnings("unused")
    boolean existsByEmail(String email);

    /**
     * Counts the total number of email addresses associated with a specific user account.
     *
     * <p>Derived from the {@code countByUserId} naming convention; traverses the
     * {@code user_id} foreign key. Used by the service to enforce the per-user
     * cap ({@code MAX_EMAILS_PER_USER}) on {@code addEmail} and the
     * "last email cannot be removed" rule on {@code removeEmail}.</p>
     *
     * @param userId the unique identifier of the user; must not be {@code null}
     * @return the count of associated emails; {@code 0} if the user has none,
     *         never {@code null}
     */
    @SuppressWarnings("unused")
    long countByUserId(UUID userId);

    /**
     * Retrieves all email addresses associated with a specific user.
     *
     * <p>Derived from the {@code findByUserId} naming convention. The result is
     * not ordered; callers that need a stable order (e.g. to find the primary
     * email) should sort or filter explicitly. An empty list is returned for a
     * user with no emails, never {@code null}.</p>
     *
     * <p>Used by the service to inspect the full collection when checking
     * whether a primary exists before promoting a newly verified email.</p>
     *
     * @param userId the unique identifier of the user; must not be {@code null}
     * @return a list of {@link UserEmail} entities belonging to the user;
     *         possibly empty, never {@code null}
     */
    @SuppressWarnings("unused")
    List<UserEmail> findByUserId(UUID userId);

    /**
     * Retrieves a specific email record by its unique identifier, ensuring it belongs to the specified user.
     *
     * <p>Derived from {@code findByIdAndUserId}; the {@code And} combines two
     * equality predicates, so the result is a single optional match. This is
     * the preferred lookup for authenticated flows: a mismatched
     * {@code userId}/{@code id} pair yields {@link Optional#empty()} instead of
     * exposing another user's record, which prevents IDOR issues at the
     * persistence layer.</p>
     *
     * <p>Note the parameter order: {@code (id, userId)}, matching the entity
     * field names in {@link UserEmail#getId()} and {@link UserEmail#getUser()}.
     * Spring Data parses the method name left-to-right, so the order matters
     * for readability (though not for correctness at runtime).</p>
     *
     * @param id     the unique identifier of the user email record; must not be
     *               {@code null}
     * @param userId the unique identifier of the user owning the record; must
     *               not be {@code null}
     * @return an {@link Optional} containing the matching {@link UserEmail} if
     *         it exists <em>and</em> belongs to {@code userId}; otherwise
     *         {@link Optional#empty()}
     */
    @SuppressWarnings("unused")
    Optional<UserEmail> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Retrieves a {@link UserEmail} record by its email address.
     *
     * <p>Derived from the method name convention (Spring Data JPA); relies on the
     * global uniqueness of the {@code email} column, so the result is a single
     * optional match. Used by {@code findVerifiedOwner} to resolve a login
     * identifier to its owning user, with the verified filter applied in the
     * service layer.</p>
     *
     * <p>Because the column is unique, this method never returns more than one
     * record. If the uniqueness constraint were ever relaxed (e.g. to allow
     * multiple users to register the same address as unverified), this method
     * would need to change to {@code findAllByEmail} or to a more specific
     * predicate.</p>
     *
     * <p>The {@link jakarta.persistence.EntityGraph} on {@code user} instructs
     * Hibernate to fetch the associated {@link User} in the same query, avoiding
     * the N+1 select that a lazy load would otherwise trigger when callers access
     * {@code userEmail.getUser()}. This is safe here because the relationship is
     * {@code ManyToOne}, so the join does not multiply rows.</p>
     *
     * @param email the email address to search for; must be in canonical form
     *              (trimmed, lower-cased) or the lookup may miss the record
     * @return an {@link java.util.Optional} containing the matching
     *         {@link UserEmail} if found; otherwise {@link java.util.Optional#empty()}
     */
    @SuppressWarnings("unused")
    @EntityGraph(attributePaths = "user")
    Optional<UserEmail> findByEmail(String email);

    /**
     * Retrieves a {@link UserEmail} record scoped by both email ID and owning user ID,
     * eagerly fetching the associated {@link User} in a single query.
     *
     * <p>Uses a {@code JOIN FETCH} on {@code ue.user} to avoid lazy-loading or N+1
     * queries when callers access {@code userEmail.getUser()}. Enforces ownership by
     * matching both {@code ue.id} and {@code ue.user.id}, returning
     * {@link Optional#empty()} when either is missing or mismatched.</p>
     *
     * @param emailId the unique identifier of the user email record; must not be
     *                {@code null}
     * @param userId  the unique identifier of the user owning the record; must
     *                not be {@code null}
     * @return an {@link Optional} containing the matching {@link UserEmail} with its
     *         {@code user} initialized if found; otherwise {@link Optional#empty()}
     */
    @SuppressWarnings("unused")
    @Query("""
    SELECT ue
    FROM UserEmail ue
    JOIN FETCH ue.user
    WHERE ue.id = :emailId
      AND ue.user.id = :userId
    """)
    Optional<UserEmail> findByIdAndUserIdWithUser(
            UUID emailId,
            UUID userId
    );
}