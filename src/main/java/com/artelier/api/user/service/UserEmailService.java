package com.artelier.api.user.service;

import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.exception.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service interface for managing user email addresses, handling secondary email
 * additions, verification tokens, setting primary contact channels, and removing
 * associated emails.
 *
 * <p>This service owns the lifecycle of the {@code UserEmail} aggregate: creation,
 * verification, primary-channel selection, and deletion. It is the single place
 * where the invariants of the email collection are enforced (e.g. at most one
 * primary email per user, no duplicate addresses, verified-status transitions).</p>
 *
 * <p>Operations that mutate state are expected to be transactional and to enforce
 * the user's ownership of the target email: a caller must not be able to mutate an
 * email record belonging to another user by passing a mismatched {@code userId} /
 * {@code emailId} pair. Implementations should reject such attempts with an
 * appropriate domain exception rather than silently ignoring them.</p>
 *
 * <p>Email addresses are normalized (trimmed and lower-cased) before persistence
 * and comparison, so callers may pass them in any case.</p>
 *
 * <h2>Asynchronous verification flow</h2>
 * <p>Operations that issue a verification token ({@link #addEmail(UUID, String)}
 * and {@link #resendVerificationEmail(UUID, UUID)}) do not send the email inline.
 * Instead, they publish an {@code EmailVerificationRequested} event to Kafka,
 * which is consumed asynchronously by the email service. As a consequence:</p>
 * <ul>
 *   <li>The returned {@link UserEmailResponse} reflects the persisted state of
 *       the email record, not the delivery status of the email.</li>
 *   <li>A failure to publish the event does not fail the operation: the email
 *       record is still created (or the token still rotated), and the caller
 *       receives a successful response. The missing email is recoverable via
 *       {@link #resendVerificationEmail(UUID, UUID)}.</li>
 *   <li>Clients should not assume the verification email has been delivered by
 *       the time the response is received.</li>
 * </ul>
 *
 * @see UserEmailResponse
 * @see com.artelier.api.user.entity.UserEmail
 */
public interface UserEmailService {

    /**
     * Adds a new email address to the specified user account.
     *
     * <p>The new address is created in an unverified state and a verification
     * token is issued and sent to it. The address must not already be associated
     * with the same user; adding a duplicate is a caller error. Whether an
     * address already verified by <em>another</em> user may be added is a policy
     * decision enforced by the implementation (typically it is rejected to
     * preserve global uniqueness of verified addresses).</p>
     *
     * <p>The operation is expected to be transactional with respect to the
     * database: either the email record is persisted or nothing is. The
     * verification email is dispatched asynchronously (see the class-level
     * "Asynchronous verification flow" note) and is not part of the database
     * transaction, so a successful return does not imply that the email has
     * been delivered.</p>
     *
     * @param userId the unique identifier of the user; must not be {@code null}
     * @param email  the new email address to add; must not be {@code null} or
     *               blank and must be a syntactically valid address
     * @return a {@link UserEmailResponse} describing the newly added, unverified
     *         email; never {@code null}
     * @throws UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws IllegalArgumentException if {@code userId} or {@code email} is
     *         {@code null}/blank, or if the address is malformed
     * @throws IllegalStateException if the address is already associated with
     *         the user, or if a conflicting verified address exists under the
     *         implementation's uniqueness policy
     */
    UserEmailResponse addEmail(UUID userId, String email);

    /**
     * Finds and returns the verified owner associated with a given email address.
     *
     * <p>Only <em>verified</em> email records are considered: an unverified
     * address never resolves to an owner, even if it exists in the database.
     * This is the lookup used by authentication flows to map a login identifier
     * to a user, so returning an owner for an unverified address would be a
     * security issue.</p>
     *
     * <p>The lookup is case-insensitive thanks to address normalization performed
     * on write.</p>
     *
     * @param email the email address to search for; must not be {@code null} or
     *              blank
     * @return an {@link Optional} containing the verified {@link User} owner if
     *         a verified record exists for {@code email}, otherwise
     *         {@link Optional#empty()}; never {@code null}
     * @throws IllegalArgumentException if {@code email} is {@code null} or blank
     */
    Optional<User> findVerifiedOwner(String email);

    /**
     * Verifies an email address using the provided verification token.
     *
     * <p>The token is parsed and validated by the email-verification token
     * service; a malformed, tampered, or expired token results in an
     * {@code InvalidEmailVerificationTokenException} (mapped to HTTP 400 by the
     * global handler). On success, the email record identified by the token's
     * subject is marked as verified.</p>
     *
     * <p>Verification is idempotent: verifying an already-verified address is a
     * no-op that returns the current state, so that repeated clicks on a
     * verification link do not fail. Note that idempotency here means the
     * <em>state transition</em> is idempotent; the token is still validated on
     * every call, so an expired token fails even for an already-verified
     * address.</p>
     *
     * @param token the cryptographic or time-sensitive verification token sent
     *              to the email; must not be {@code null} or blank
     * @return a {@link UserEmailResponse} describing the email after
     *         verification; never {@code null}
     * @throws com.artelier.api.verification.exception.InvalidEmailVerificationTokenException
     *         if the token is invalid, expired, or has a malformed subject
     * @throws UserEmailNotFoundException if the
     *         token is valid but no email record exists for its subject (e.g.
     *         the record was deleted after the token was issued)
     */
    UserEmailResponse verifyEmail(String token);

    /**
     * Looks up the user's email record, issues a new verification token, publishes
     * an {@code EmailVerificationRequested} event, and returns the email response DTO.
     *
     * <p>Ownership is enforced by the {@code (emailId, userId)} pair. Only
     * unverified addresses are re-verifiable; verified addresses are returned
     * unchanged (idempotent no-op). Per-address rate limiting is enforced
     * before issuing a new token and is surfaced as
     * {@link com.artelier.api.verification.exception.VerificationRateLimitedException}.</p>
     *
     * @param userId  unique identifier of the user owning the email
     * @param emailId unique identifier of the email address to verify
     * @return {@link UserEmailResponse} representing the target user email record
     * @throws UserEmailNotFoundException
     *         if no email matches {@code (emailId, userId)}
     * @throws com.artelier.api.verification.exception.VerificationRateLimitedException
     *         if a verification email was sent too recently
     */
    UserEmailResponse resendVerificationEmail(UUID userId, UUID emailId);

    /**
     * Sets a specific email address as the primary contact channel for the user.
     *
     * <p>At most one email per user is primary. Setting a new primary atomically
     * clears the previous primary flag, so the operation is safe to call
     * concurrently only if the implementation serializes it (e.g. via a
     * transactional update or an optimistic lock).</p>
     *
     * <p>Only a <em>verified</em> email may become primary: an unverified
     * address cannot be used as a contact channel. Implementations should
     * reject attempts to promote an unverified address.</p>
     *
     * <p>Setting the already-primary address as primary is idempotent and must
     * not fail.</p>
     *
     * @param userId  the unique identifier of the user; must not be {@code null}
     * @param emailId the unique identifier of the email address to designate as
     *                primary; must not be {@code null}
     * @return a {@link UserEmailResponse} describing the email now marked
     *         primary; never {@code null}
     * @throws UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws UserEmailNotFoundException if no
     *         email exists with the given {@code emailId} for that user
     * @throws IllegalStateException if the target email is not verified
     * @throws IllegalArgumentException if {@code userId} or {@code emailId} is
     *         {@code null}
     */
    UserEmailResponse setPrimary(UUID userId, UUID emailId);

    /**
     * Removes an associated email address from the user account.
     *
     * <p>Removal is expected to be subject to the account's invariants: a user
     * must retain at least one email, and the primary email cannot be removed
     * while it is primary (the caller must first promote another address via
     * {@link #setPrimary(UUID, UUID)}). Implementations should enforce these
     * rules and reject violations rather than leaving the account in an
     * inconsistent state.</p>
     *
     * <p>The operation is idempotent with respect to the target: removing an
     * already-removed address is a no-op. Removing an address that belongs to
     * another user must be rejected as if it did not exist, to avoid leaking
     * the existence of foreign records.</p>
     *
     * @param userId  the unique identifier of the user; must not be {@code null}
     * @param emailId the unique identifier of the email address to remove; must
     *                not be {@code null}
     * @throws UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws UserEmailNotFoundException if no
     *         email exists with the given {@code emailId} for that user
     * @throws IllegalStateException if removal would violate an account
     *         invariant (e.g. removing the last email or the current primary)
     * @throws IllegalArgumentException if {@code userId} or {@code emailId} is
     *         {@code null}
     */
    void removeEmail(UUID userId, UUID emailId);

    /**
     * Checks whether the given email address is already registered by any user,
     * regardless of its verification status.
     *
     * <p>The address is normalized before lookup, so the check is
     * case-insensitive.</p>
     *
     * @param email the email address to check; must not be {@code null}, blank,
     *              or malformed
     * @return {@code true} if a record exists for {@code email} (verified or
     *         not); {@code false} otherwise
     * @throws IllegalArgumentException if {@code email} is {@code null}, blank,
     *                                  or malformed
     */
    boolean existsByEmail(String email);

    /**
     * Adds an already-verified email address to the specified user account and
     * marks it as primary.
     *
     * <p>Intended for trusted external identity providers (such as Google
     * Sign-In) that have already verified ownership of the address. No
     * verification email or Kafka event is dispatched.</p>
     *
     * @param userId the unique identifier of the user; must not be {@code null}
     * @param email  the verified email address to add; must not be {@code null},
     *               blank, or malformed
     * @return a {@link UserEmailResponse} describing the newly added verified
     *         primary email; never {@code null}
     * @throws UserNotFoundException                   if no user exists with {@code userId}
     * @throws UserSuspendedException                  if the user is suspended
     * @throws UserEmailAlreadyRegisteredException     if the address is already registered
     * @throws EmailCollectionPolicyViolationException if the user already holds the maximum number of emails
     * @throws IllegalArgumentException                if {@code userId} or {@code email} is invalid
     */
    UserEmailResponse addVerifiedPrimaryEmail(UUID userId, String email);


    /**
     * Returns all email addresses associated with the specified user.
     *
     * <p>The returned list is a read-only projection containing the email
     * identifier, address, primary designation and verification state.
     * The operation does not expose verification tokens or other
     * sensitive information.</p>
     *
     * @param userId the identifier of the user whose emails are requested;
     *               must not be null
     * @return a non-null list of email addresses, possibly empty
     * @throws com.artelier.api.user.exception.UserNotFoundException
     *         if no user exists with the given userId
     * @throws IllegalArgumentException if userId is null
     */
    List<UserEmailResponse> listEmails(UUID userId);
}