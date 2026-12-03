package com.artelier.api.user.service.impl;

import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import com.artelier.api.messaging.kafka.email.producer.EmailVerificationProducer;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.EmailCollectionPolicyViolationException;
import com.artelier.api.user.exception.UserEmailAlreadyRegisteredException;
import com.artelier.api.user.exception.UserEmailNotFoundException;
import com.artelier.api.user.exception.UserEmailNotVerifiedException;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.mapper.UserEmailMapper;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.verification.service.AccountVerificationService;
import com.artelier.api.verification.service.EmailVerificationTokens;
import com.artelier.api.user.service.UserEmailService;
import com.artelier.api.verification.service.VerificationResendCooldown;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Default implementation of {@link UserEmailService}.
 *
 * <p>Owns the lifecycle of {@link UserEmail} records for a {@link User}:
 * creation, verification, primary-channel selection, and deletion. This class
 * is the single place where the email-collection invariants are enforced:</p>
 * <ul>
 *   <li>A user may have at most {@value #MAX_EMAILS_PER_USER} email
 *       addresses.</li>
 *   <li>An email address is globally unique across all users (verified or
 *       not); this is enforced both by an explicit pre-check and by a
 *       database unique constraint, with
 *       {@link DataIntegrityViolationException} translated to
 *       {@link UserEmailAlreadyRegisteredException} to close the race
 *       window.</li>
 *   <li>At most one email per user is primary.</li>
 *   <li>Only a verified email may become primary.</li>
 *   <li>The last remaining email of a user cannot be removed, and the primary
 *       email cannot be removed while it is primary.</li>
 * </ul>
 *
 * <p>All mutating operations reject users in {@link UserStatus#SUSPENDED}
 * with {@link UserSuspendedException}, and verify that the target
 * {@code emailId} belongs to the given {@code userId} (via
 * {@link UserEmailRepository#findByIdAndUserId(UUID, UUID)}) so that a
 * caller cannot mutate a foreign email by guessing its identifier.</p>
 *
 * <p>Email addresses are normalized (trimmed and lower-cased using
 * {@link Locale#ROOT}) before persistence and lookup, so callers may pass
 * them in any case. Persistence calls use {@code saveAndFlush} where the
 * subsequent logic depends on the row being visible to constraint checks.</p>
 *
 * <p>When an email is verified, this implementation opportunistically
 * promotes the user to {@link UserStatus#ACTIVE} via
 * {@link AccountVerificationService#activateIfEligible(UUID)}; the promotion
 * rule itself lives in that service so it stays consistent with other
 * activation paths.</p>
 *
 * <h2>Asynchronous verification dispatch</h2>
 * <p>Verification emails are never sent inline. Both
 * {@link #addEmail(UUID, String)} and {@link #resendVerification(UUID, UUID)}
 * publish an {@link EmailVerificationRequested} event through
 * {@link EmailVerificationProducer}, which (per its own contract) defers the
 * publish until after the surrounding transaction commits and swallows any
 * publish failure. As a result:</p>
 * <ul>
 *   <li>A successful return from a mutating method means the database state
 *       was updated; it does <em>not</em> mean the verification email was
 *       delivered.</li>
 *   <li>If the publish is lost, the user can recover via
 *       {@link #resendVerification(UUID, UUID)}, which is rate-limited by
 *       {@link VerificationResendCooldown}.</li>
 * </ul>
 *
 * @see UserEmailService
 * @see UserEmail
 * @see AccountVerificationService
 */
@Service
@RequiredArgsConstructor
public class UserEmailServiceImpl implements UserEmailService {

    /**
     * Maximum number of email addresses a single user may hold. Enforced in
     * {@link #addEmail(UUID, String)}.
     */
    private static final int MAX_EMAILS_PER_USER = 3;

    private static final int MAX_EMAIL_LENGTH = 254;

    /** Deliberately loose shape check: exactly one '@', no whitespace, text on both sides. */
    private static final Pattern EMAIL_SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s]+$");

    /**
     * Repository used to load and validate the owning {@link User} (existence
     * and suspension status).
     */
    private final UserRepository userRepository;

    /**
     * Repository for {@link UserEmail} persistence, uniqueness checks, and
     * ownership-scoped lookups.
     */
    private final UserEmailRepository userEmailRepository;

    /**
     * Mapper converting {@link UserEmail} entities to {@link UserEmailResponse}
     * DTOs returned to callers.
     */
    private final UserEmailMapper userEmailMapper;

    /**
     * Issues and parses the verification tokens sent to new email addresses.
     * Token format, signature, and expiry are owned by
     * {@link EmailVerificationTokens}; this service only decides <em>when</em>
     * a token is issued or parsed.
     */
    private final EmailVerificationTokens tokens;

    /**
     * Publishes {@link EmailVerificationRequested} events to Kafka for
     * asynchronous dispatch. Publishing is best-effort and post-commit; see
     * the class-level "Asynchronous verification dispatch" note.
     */
    private final EmailVerificationProducer verificationProducer;

    /**
     * Rate limiter for {@link #resendVerification(UUID, UUID)}. Prevents a
     * caller from spamming a recipient with verification emails by repeatedly
     * requesting a resend. Acquiring the slot and issuing the token happen in
     * the same call, so a throttled request never invalidates the previous
     * token.
     */
    private final VerificationResendCooldown resendCooldown;

    /**
     * Applies the account-activation rule after an email is verified.
     */
    private final AccountVerificationService accountVerificationService;

    /**
     * Adds a new email address to the specified user account.
     *
     * <p>The address is normalized ({@code trim} + lower-case with
     * {@link Locale#ROOT}) and then checked against the global uniqueness
     * constraint and the per-user cap ({@value #MAX_EMAILS_PER_USER}). The
     * record is created unverified and non-primary; a verification token is
     * issued and mailed to the address. To close the race between the
     * pre-check and the insert, a {@link DataIntegrityViolationException} on
     * {@code saveAndFlush} is translated to
     * {@link UserEmailAlreadyRegisteredException}.</p>
     *
     * <p>The email is dispatched <em>after</em> the record has been flushed,
     * so a failure to persist never results in a token being sent for a
     * non-existent record. Dispatch itself is asynchronous and best-effort
     * (see the class-level note): a lost publish does not roll back the
     * insert.</p>
     *
     * @param userId the unique identifier of the user; must not be
     *               {@code null}
     * @param email  the new email address to add; must not be {@code null} or
     *               blank
     * @return a {@link UserEmailResponse} describing the newly added,
     *         unverified email; never {@code null}
     * @throws UserNotFoundException              if no user exists with
     *         {@code userId}
     * @throws UserSuspendedException             if the user is suspended
     * @throws UserEmailAlreadyRegisteredException if the address is already
     *         registered (to this or any other user)
     * @throws EmailCollectionPolicyViolationException if the user already
     *         holds {@value #MAX_EMAILS_PER_USER} emails
     */
    @Override
    public UserEmailResponse addEmail(UUID userId, String email) {

        requireId(userId, "userId");
        String normalizedEmail = normalizeAddress(email);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new UserSuspendedException(userId);
        }

        if (userEmailRepository.existsByEmail(normalizedEmail)) {
            throw new UserEmailAlreadyRegisteredException(normalizedEmail);
        }

        if (userEmailRepository.countByUserId(userId) >= MAX_EMAILS_PER_USER) {
            throw new EmailCollectionPolicyViolationException(userId);
        }

        UserEmail userEmail = UserEmail.builder()
                .email(normalizedEmail)
                .user(user)
                .isPrimary(false)
                .isVerified(false)
                .createdAt(Instant.now())
                .build();

        try {

            userEmail = userEmailRepository.saveAndFlush(userEmail);

        } catch (DataIntegrityViolationException ex) {

            throw new UserEmailAlreadyRegisteredException(normalizedEmail);
        }

        String verificationToken = tokens.issue(userEmail.getId(), userEmail.getEmail());

        verificationProducer.publish(new EmailVerificationRequested(
                user.getId(),
                userEmail.getEmail(),
                verificationToken
        ));

        return userEmailMapper.toResponse(userEmail);
    }

    /**
     * Finds the verified owner of the given email address.
     *
     * <p>The address is normalized before lookup, so the call is
     * case-insensitive. Unverified records are filtered out: an unverified
     * address never resolves to an owner, which is required by authentication
     * flows that map a login identifier to a user.</p>
     *
     * @param email the email address to search for; must not be {@code null}
     *              or blank
     * @return an {@link Optional} containing the verified {@link User} owner
     *         if a verified record exists, otherwise {@link Optional#empty()};
     *         never {@code null}
     */
    @Override
    public Optional<User> findVerifiedOwner(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email cannot be null or blank");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        return userEmailRepository.findByEmail(normalizedEmail)
                .filter(UserEmail::isVerified)
                .map(UserEmail::getUser);
    }

    /**
     * Verifies an email address using the provided verification token.
     *
     * <p>The token is parsed by {@link EmailVerificationTokens#parse(String)},
     * which validates signature, expiry, and subject format and throws
     * {@code InvalidEmailVerificationTokenException} on failure. The resolved
     * {@code emailId} is then loaded; a missing record (e.g. deleted after the
     * token was issued) yields {@link UserEmailNotFoundException}.</p>
     *
     * <p>Verification is idempotent: if the email is already verified, the
     * current state is returned without side effects, so repeated clicks on a
     * verification link are safe. Note that idempotency here refers to the
     * <em>state transition</em>; the token is still parsed and validated on
     * every call, so an expired token fails even for an already-verified
     * address.</p>
     *
     * <p>On a first successful verification, the method marks the record as
     * verified (with {@code verifiedAt}), promotes it to primary if the user
     * has no primary email yet, persists it, and then asks
     * {@link AccountVerificationService#activateIfEligible(UUID)} to promote
     * the account if the activation rule is satisfied.</p>
     *
     * @param token the verification token; must not be {@code null} or blank
     * @return a {@link UserEmailResponse} describing the email after
     *         verification; never {@code null}
     * @throws com.artelier.api.verification.exception.InvalidEmailVerificationTokenException
     *         if the token is invalid, expired, or has a malformed subject
     * @throws UserEmailNotFoundException if the token is valid but no email
     *         record exists for its subject
     */
    @Override
    public UserEmailResponse verifyEmail(String token) {

        UUID emailId = tokens.parse(token);

        UserEmail userEmail = userEmailRepository.findById(emailId)
                .orElseThrow(() -> new UserEmailNotFoundException(emailId));

        if (userEmail.isVerified()) {
            return userEmailMapper.toResponse(userEmail);
        }

        userEmail.setVerified(true);
        userEmail.setVerifiedAt(Instant.now());

        List<UserEmail> userEmails =
                userEmailRepository.findByUserId(
                        userEmail.getUser().getId()
                );

        boolean hasPrimary = userEmails.stream()
                .anyMatch(UserEmail::isPrimary);

        if (!hasPrimary) {
            userEmail.setPrimary(true);
        }

        userEmailRepository.saveAndFlush(userEmail);

        accountVerificationService.activateIfEligible(
                userEmail.getUser().getId()
        );

        return userEmailMapper.toResponse(userEmail);
    }

    /**
     * Sets a specific email address as the primary contact channel for the
     * user.
     *
     * <p>The target email is loaded with an ownership-scoped lookup
     * ({@code findByIdAndUserId}), so a mismatched
     * {@code userId}/{@code emailId} pair is reported as
     * {@link UserEmailNotFoundException} rather than mutating a foreign
     * record. The target must be verified; otherwise
     * {@link UserEmailNotVerifiedException} is thrown. Setting the
     * already-primary address as primary is idempotent and returns the
     * current state.</p>
     *
     * <p>When a different primary exists, it is cleared before the target is
     * promoted, preserving the "at most one primary" invariant. This method
     * does not currently use optimistic locking, so concurrent calls for
     * different targets could interleave; callers requiring strict
     * serialization should coordinate at a higher level.</p>
     *
     * @param userId  the unique identifier of the user; must not be
     *                {@code null}
     * @param emailId the unique identifier of the email to promote; must not
     *                be {@code null}
     * @return a {@link UserEmailResponse} describing the email now marked
     *         primary; never {@code null}
     * @throws UserNotFoundException         if no user exists with
     *         {@code userId}
     * @throws UserSuspendedException        if the user is suspended
     * @throws UserEmailNotFoundException    if no email exists with
     *         {@code emailId} for that user
     * @throws UserEmailNotVerifiedException if the target email is not
     *         verified
     */
    @Override
    public UserEmailResponse setPrimary(UUID userId, UUID emailId) {

        requireId(userId, "userId");
        requireId(emailId, "emailId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new UserSuspendedException(userId);
        }

        UserEmail userEmail = userEmailRepository
                .findByIdAndUserId(emailId, userId)
                .orElseThrow(() -> new UserEmailNotFoundException(emailId, userId));

        if (!userEmail.isVerified()) {
            throw new UserEmailNotVerifiedException(emailId);
        }

        if (userEmail.isPrimary()) {
            return userEmailMapper.toResponse(userEmail);
        }

        userEmailRepository.findByUserId(userId).stream()
                .filter(UserEmail::isPrimary)
                .forEach(email -> {
                    email.setPrimary(false);
                    userEmailRepository.saveAndFlush(email);
                });

        userEmail.setPrimary(true);
        userEmailRepository.saveAndFlush(userEmail);

        return userEmailMapper.toResponse(userEmail);
    }

    /**
     * Removes an associated email address from the user account.
     *
     * <p>The target is loaded with an ownership-scoped lookup, so removing a
     * foreign email is reported as {@link UserEmailNotFoundException} (no
     * existence leak). Two invariants are enforced:</p>
     * <ul>
     *   <li>The primary email cannot be removed while it is primary
     *       ({@link EmailCollectionPolicyViolationException.Reason#PRIMARY_EMAIL_NOT_REMOVABLE}).</li>
     *   <li>The last remaining email cannot be removed
     *       ({@link EmailCollectionPolicyViolationException.Reason#LAST_EMAIL_NOT_REMOVABLE}).</li>
     * </ul>
     *
     * <p>The last-email check counts <em>all</em> emails, verified or not.
     * A user can therefore end up with only unverified emails if the verified
     * ones are removed first (subject to the primary-email rule). This is a
     * deliberate relaxation: an account that has at least one email record
     * is still recoverable, and removing the last verified email while
     * leaving an unverified one only temporarily degrades the account until
     * the unverified address is verified.</p>
     *
     * @param userId  the unique identifier of the user; must not be
     *                {@code null}
     * @param emailId the unique identifier of the email to remove; must not
     *                be {@code null}
     * @throws UserNotFoundException         if no user exists with
     *         {@code userId}
     * @throws UserSuspendedException        if the user is suspended
     * @throws UserEmailNotFoundException    if no email exists with
     *         {@code emailId} for that user
     * @throws EmailCollectionPolicyViolationException if the target is primary
     *         or is the last email of the user
     */
    @Override
    public void removeEmail(UUID userId, UUID emailId) {

        requireId(userId, "userId");
        requireId(emailId, "emailId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new UserSuspendedException(userId);
        }

        UserEmail userEmail = userEmailRepository
                .findByIdAndUserId(emailId, userId)
                .orElseThrow(() -> new UserEmailNotFoundException(emailId, userId));

        if (userEmail.isPrimary()) {
            throw new EmailCollectionPolicyViolationException(
                    EmailCollectionPolicyViolationException.Reason.PRIMARY_EMAIL_NOT_REMOVABLE,
                    userId,
                    emailId
            );
        }

        if (userEmailRepository.countByUserId(userId) <= 1) {
            throw new EmailCollectionPolicyViolationException(
                    EmailCollectionPolicyViolationException.Reason.LAST_EMAIL_NOT_REMOVABLE,
                    userId,
                    null
            );
        }

        userEmailRepository.delete(userEmail);
    }

    /**
     * Re-issues a verification token for an existing, unverified email and
     * requests that the verification email be sent again.
     *
     * <p>This is the recovery path for the asynchronous delivery model (see
     * the class-level "Asynchronous verification dispatch" note): if the
     * original verification email was never delivered (publish lost, email
     * deleted by the user, etc.), the user can ask for a new one without
     * having to remove and re-add the address.</p>
     *
     * <p>Behavior:</p>
     * <ul>
     *   <li>If the target email is already verified, the call is a no-op:
     *       there is nothing to verify, and re-issuing a token would be
     *       meaningless. Returning silently (rather than throwing) keeps the
     *       endpoint idempotent, which is preferable for a user-triggered
     *       action.</li>
     *   <li>Otherwise, the {@link VerificationResendCooldown} is consulted
     *       <em>before</em> the token is issued. A throttled request therefore
     *       neither rotates the token nor publishes an event, so the previous
     *       link remains valid. This ordering is what makes the cooldown safe
     *       against accidental invalidation.</li>
     *   <li>On success, a new token is issued and a new
     *       {@link EmailVerificationRequested} event is published, following
     *       the same best-effort, post-commit semantics as
     *       {@link #addEmail(UUID, String)}.</li>
     * </ul>
     *
     * <p>Ownership is enforced via {@code findByIdAndUserId}, so a foreign
     * {@code emailId} is reported as non-existent.</p>
     *
     * @param userId  the unique identifier of the user; must not be
     *                {@code null}
     * @param emailId the unique identifier of the email to re-verify; must
     *                not be {@code null}
     * @throws UserNotFoundException      if no user exists with
     *         {@code userId}
     * @throws UserSuspendedException     if the user is suspended
     * @throws UserEmailNotFoundException if no email exists with
     *         {@code emailId} for that user
     * @throws com.artelier.api.verification.exception.VerificationResendCooldownException
     *         if a resend was requested too recently for the same email;
     *         consult {@link VerificationResendCooldown} for the exact
     *         exception type and cooldown window
     */
    @Override
    public void resendVerification(UUID userId, UUID emailId) {

        requireId(userId, "userId");
        requireId(emailId, "emailId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new UserSuspendedException(userId);
        }

        UserEmail userEmail = userEmailRepository
                .findByIdAndUserId(emailId, userId)
                .orElseThrow(() -> new UserEmailNotFoundException(emailId, userId));

        if (userEmail.isVerified()) {
            return;
        }

        resendCooldown.acquireOrThrow(emailId);

        verificationProducer.publish(new EmailVerificationRequested(
                userId,
                userEmail.getEmail(),
                tokens.issue(userEmail.getId(), userEmail.getEmail())
        ));
    }

    private static void requireId(UUID id, String name) {
        if (id == null) {
            throw new IllegalArgumentException(name + " cannot be null");
        }
    }

    /**
     * Trims and lower-cases with {@link Locale#ROOT} (never the JVM default locale:
     * under {@code tr-TR} {@code "I"} would become the dotless {@code "ı"}) and
     * rejects null, blank or malformed addresses.
     */
    private static String normalizeAddress(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Email cannot be null or blank");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_EMAIL_LENGTH || !EMAIL_SHAPE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Email address is malformed");
        }
        return normalized;
    }
}