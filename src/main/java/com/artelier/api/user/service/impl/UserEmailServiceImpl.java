package com.artelier.api.user.service.impl;

import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import com.artelier.api.messaging.kafka.email.producer.EmailVerificationProducer;
import com.artelier.api.shared.util.Arguments;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.*;
import com.artelier.api.user.mapper.UserEmailMapper;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.UserEmailService;
import com.artelier.api.verification.exception.VerificationRateLimitedException;
import com.artelier.api.verification.service.AccountVerificationService;
import com.artelier.api.verification.service.EmailVerificationTokens;
import com.artelier.api.verification.service.VerificationRateLimiter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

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
 * ownership-scoped lookups such as
 * {@link UserEmailRepository#findByIdAndUserId(UUID, UUID)} or
 * {@link UserEmailRepository#findByIdAndUserIdWithUser(UUID, UUID)}) so that a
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
 * {@link #addEmail(UUID, String)} and {@link #resendVerificationEmail(UUID, UUID)}
 * publish an {@link EmailVerificationRequested} event through
 * {@link EmailVerificationProducer}, which (per its own contract) defers the
 * publishing until after the surrounding transaction commits and swallows any
 * publish failure. As a result:</p>
 * <ul>
 *   <li>A successful return from a mutating method means the database state
 *       was updated; it does <em>not</em> mean the verification email was
 *       delivered.</li>
 *   <li>If the publishing is lost, the user can recover via
 *       {@link #resendVerificationEmail(UUID, UUID)}, which is rate-limited by
 *       {@link VerificationRateLimiter}.</li>
 * </ul>
 *
 * @see UserEmailService
 * @see UserEmail
 * @see AccountVerificationService
 */
@Service
@RequiredArgsConstructor
@Transactional
public class UserEmailServiceImpl implements UserEmailService {

    /**
     * Maximum number of email addresses a single user may hold. Enforced in
     * {@link #addEmail(UUID, String)}.
     */
    private static final int MAX_EMAILS_PER_USER = 3;

    /**
     * Maximum allowed length (in characters) of a normalized email address.
     */
    private static final int MAX_EMAIL_LENGTH = 254;

    /**
     * Parameter label used when validating non-null {@code userId} arguments.
     */
    private static final String USER_ID_PARAM = "userId";

    /**
     * Parameter label used when validating non-null {@code emailId} arguments.
     */
    private static final String EMAIL_ID_PARAM = "emailId";

    /**
     * Deliberately loose shape check: exactly one '@', no whitespace, text on both sides.
     */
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
    private final EmailVerificationTokens emailVerificationTokens;

    /**
     * Publishes {@link EmailVerificationRequested} events to Kafka for
     * asynchronous dispatch. Publishing is best-effort and post-commit; see
     * the class-level "Asynchronous verification dispatch" note.
     */
    private final EmailVerificationProducer verificationProducer;

    /**
     * Applies the account-activation rule after an email is verified.
     */
    private final AccountVerificationService accountVerificationService;

    /**
     * Enforces per-email cooldowns on verification email resends.
     */
    private final VerificationRateLimiter verificationRateLimiter;

    /**
     * Trims and lower-cases with {@link Locale#ROOT} (never the JVM default locale:
     * under {@code tr-TR} {@code "I"} would become the dotless {@code "ı"}) and
     * rejects null, blank or malformed addresses.
     *
     * @param raw raw email string to normalize and validate
     * @return canonical trimmed, lower-cased email address
     * @throws IllegalArgumentException if {@code raw} is null, blank, exceeds
     *                                  {@value #MAX_EMAIL_LENGTH}, or fails {@link #EMAIL_SHAPE}
     */
    private static String normalizeAddress(String raw) {
        Arguments.requireNonNull(raw, "Email");

        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_EMAIL_LENGTH || !EMAIL_SHAPE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Email address is malformed");
        }
        return normalized;
    }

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
     * unverified email; never {@code null}
     * @throws UserNotFoundException                   if no user exists with
     *                                                 {@code userId}
     * @throws UserSuspendedException                  if the user is suspended
     * @throws UserEmailAlreadyRegisteredException     if the address is already
     *                                                 registered (to this or any other user)
     * @throws EmailCollectionPolicyViolationException if the user already
     *                                                 holds {@value #MAX_EMAILS_PER_USER} emails
     */
    @Override
    public UserEmailResponse addEmail(UUID userId, String email) {
        requireNonNull(userId, USER_ID_PARAM);
        requireNonNull(email, "email");

        String normalizedEmail = normalizeAddress(email);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) {
            throw UserSuspendedException.of(userId);
        }

        if (userEmailRepository.existsByEmail(normalizedEmail)) {
            throw UserEmailAlreadyRegisteredException.of(normalizedEmail);
        }

        if (userEmailRepository.countByUserId(userId) >= MAX_EMAILS_PER_USER) {
            throw EmailCollectionPolicyViolationException.maxEmailsReached(userId);
        }

        UserEmail userEmail = userEmailMapper.toEntity(
                user,
                normalizedEmail,
                false,
                false,
                Instant.now()
        );

        try {
            userEmail = userEmailRepository.saveAndFlush(userEmail);
        } catch (DataIntegrityViolationException ex) {
            throw UserEmailAlreadyRegisteredException.of(normalizedEmail, ex);
        }

        String verificationToken = emailVerificationTokens.issue(userEmail.getId(), userEmail.getEmail());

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
     * if a verified record exists, otherwise {@link Optional#empty()};
     * never {@code null}
     */
    @Override
    @Transactional(readOnly = true)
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
     * verification; never {@code null}
     * @throws com.artelier.api.verification.exception.InvalidEmailVerificationTokenException
     *         if the token is invalid, expired, or has a malformed subject
     * @throws UserEmailNotFoundException
     *         if the token is valid but no email record exists for its subject
     */
    @Override
    public UserEmailResponse verifyEmail(String token) {
        UUID emailId = emailVerificationTokens.parse(token);

        UserEmail userEmail = userEmailRepository.findById(emailId)
                .orElseThrow(() -> UserEmailNotFoundException.byId(emailId));

        if (userEmail.canBePrimary()) {
            return userEmailMapper.toResponse(userEmail);
        }

        userEmailMapper.updateVerification(true, Instant.now(), userEmail);

        List<UserEmail> userEmails =
                userEmailRepository.findByUserId(userEmail.getUser().getId());

        boolean hasPrimary = userEmails.stream()
                .anyMatch(UserEmail::isPrimary);

        if (!hasPrimary) {
            userEmailMapper.updatePrimary(true, userEmail);
        }

        userEmailRepository.saveAndFlush(userEmail);

        accountVerificationService.activateIfEligible(userEmail.getUser().getId());

        return userEmailMapper.toResponse(userEmail);
    }

    /**
     * Resends a verification email for an unverified user email address after
     * enforcing ownership, account status, and resend rate limits.
     *
     * <p>Loads the {@link UserEmail} and its owning {@link User} via
     * {@link UserEmailRepository#findByIdAndUserIdWithUser(UUID, UUID)} so a
     * missing or non-owned record throws {@link UserEmailNotFoundException}.
     * Rejects suspended accounts with {@link UserSuspendedException}, returns
     * the current representation idempotently if already verified, and
     * enforces {@link VerificationRateLimiter} before issuing a new token and
     * publishing an {@link EmailVerificationRequested} event.</p>
     *
     * @param userId  unique identifier of the user owning the email
     * @param emailId unique identifier of the email address to verify
     * @return {@link UserEmailResponse} representing the target user email record
     * @throws UserEmailNotFoundException     if no email record matches {@code emailId} and {@code userId}
     * @throws UserSuspendedException         if the owning user account is suspended
     * @throws VerificationRateLimitedException if a resend cooldown is still active for {@code emailId}
     */
    @Override
    @Transactional
    public UserEmailResponse resendVerificationEmail(
            UUID userId,
            UUID emailId
    ) {
        requireNonNull(userId, USER_ID_PARAM);
        requireNonNull(emailId, EMAIL_ID_PARAM);

        UserEmail userEmail = userEmailRepository
                .findByIdAndUserIdWithUser(emailId, userId)
                .orElseThrow(() ->
                        UserEmailNotFoundException.byIdAndUserId(emailId, userId)
                );

        User user = userEmail.getUser();

        if (user.isSuspended()) {
            throw UserSuspendedException.of(userId);
        }

        if (userEmail.canBePrimary()) {
            return userEmailMapper.toResponse(userEmail);
        }

        verificationRateLimiter.tryAcquireOrThrow(emailId);

        String verificationToken = emailVerificationTokens.issue(
                userEmail.getId(),
                userEmail.getEmail()
        );

        verificationProducer.publish(new EmailVerificationRequested(
                userEmail.getUser().getId(),
                userEmail.getEmail(),
                verificationToken
        ));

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
     * primary; never {@code null}
     * @throws UserNotFoundException         if no user exists with
     *                                       {@code userId}
     * @throws UserSuspendedException        if the user is suspended
     * @throws UserEmailNotFoundException    if no email exists with
     *                                       {@code emailId} for that user
     * @throws UserEmailNotVerifiedException if the target email is not
     *                                       verified
     */
    @Override
    public UserEmailResponse setPrimary(UUID userId, UUID emailId) {
        requireNonNull(userId, USER_ID_PARAM);
        requireNonNull(emailId, EMAIL_ID_PARAM);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) {
            throw UserSuspendedException.of(userId);
        }

        UserEmail userEmail = userEmailRepository
                .findByIdAndUserId(emailId, userId)
                .orElseThrow(() -> UserEmailNotFoundException.byIdAndUserId(emailId, userId));

        if (!userEmail.canBePrimary()) {
            throw UserEmailNotVerifiedException.of(emailId);
        }

        if (userEmail.isPrimary()) {
            return userEmailMapper.toResponse(userEmail);
        }

        userEmailRepository.findByUserId(userId).stream()
                .filter(UserEmail::isPrimary)
                .forEach(email -> {
                    userEmailMapper.updatePrimary(false, email);
                    userEmailRepository.saveAndFlush(email);
                });

        userEmailMapper.updatePrimary(true, userEmail);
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
     * @throws UserNotFoundException                   if no user exists with
     *                                                 {@code userId}
     * @throws UserSuspendedException                  if the user is suspended
     * @throws UserEmailNotFoundException              if no email exists with
     *                                                 {@code emailId} for that user
     * @throws EmailCollectionPolicyViolationException if the target is primary
     *                                                 or is the last email of the user
     */
    @Override
    public void removeEmail(UUID userId, UUID emailId) {

        requireNonNull(userId, USER_ID_PARAM);
        requireNonNull(emailId, EMAIL_ID_PARAM);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) {
            throw UserSuspendedException.of(userId);
        }

        UserEmail userEmail = userEmailRepository
                .findByIdAndUserId(emailId, userId)
                .orElseThrow(() -> UserEmailNotFoundException.byIdAndUserId(emailId, userId));

        if (userEmail.isPrimary()) {
            throw EmailCollectionPolicyViolationException.primaryEmailNotRemovable(userId, emailId);
        }

        if (userEmailRepository.countByUserId(userId) <= 1) {
            throw EmailCollectionPolicyViolationException.lastEmailNotRemovable(userId, null);
        }

        userEmailRepository.delete(userEmail);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        String normalizedEmail = normalizeAddress(email);
        return userEmailRepository.existsByEmail(normalizedEmail);
    }

    @Override
    public UserEmailResponse addVerifiedPrimaryEmail(UUID userId, String email) {
        requireNonNull(userId, USER_ID_PARAM);
        String normalizedEmail = normalizeAddress(email);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) {
            throw UserSuspendedException.of(userId);
        }

        if (userEmailRepository.existsByEmail(normalizedEmail)) {
            throw UserEmailAlreadyRegisteredException.of(normalizedEmail);
        }

        if (userEmailRepository.countByUserId(userId) >= MAX_EMAILS_PER_USER) {
            throw EmailCollectionPolicyViolationException.maxEmailsReached(userId);
        }

        Instant now = Instant.now();
        UserEmail userEmail = userEmailMapper.toEntity(
                user,
                normalizedEmail,
                true,
                true,
                now
        );
        userEmailMapper.updateVerification(true, now, userEmail);

        try {
            userEmail = userEmailRepository.saveAndFlush(userEmail);
        } catch (DataIntegrityViolationException ex) {
            throw UserEmailAlreadyRegisteredException.of(normalizedEmail, ex);
        }

        return userEmailMapper.toResponse(userEmail);
    }

    /**
     * Retrieves the list of email addresses associated with a user.
     *
     * @param userId unique identifier of the user; must not be {@code null}.
     * @return list of email responses for the user (empty if none exist).
     * @throws IllegalArgumentException if {@code userId} is {@code null} (depending on {@code Arguments} implementation).
     * @throws UserNotFoundException if no user exists with the given {@code userId}.
     */
    @Override
    public List<UserEmailResponse> listEmails(UUID userId) {
        Arguments.requireNonNull(userId, USER_ID_PARAM);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) throw UserSuspendedException.of(userId);

        return user.getEmails().stream()
                .map(userEmailMapper::toResponse)
                .toList();
    }
}