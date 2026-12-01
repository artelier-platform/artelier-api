package com.artelier.api.user.service.impl;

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
import com.artelier.api.integration.mail.service.VerificationMailSender;
import com.artelier.api.user.mapper.UserEmailMapper;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.verification.service.AccountVerificationService;
import com.artelier.api.verification.service.EmailVerificationTokens;
import com.artelier.api.user.service.UserEmailService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Default implementation of {@link UserEmailService}.
 *
 * <p>Owns the lifecycle of {@link UserEmail} records for a {@link User}: creation,
 * verification, primary-channel selection, and deletion. This class is the single
 * place where the email-collection invariants are enforced:</p>
 * <ul>
 *   <li>A user may have at most {@value #MAX_EMAILS_PER_USER} email addresses.</li>
 *   <li>An email address is globally unique across all users (verified or not);
 *       this is enforced both by an explicit pre-check and by a database unique
 *       constraint, with {@link DataIntegrityViolationException} translated to
 *       {@link UserEmailAlreadyRegisteredException} to close the race window.</li>
 *   <li>At most one email per user is primary.</li>
 *   <li>Only a verified email may become primary.</li>
 *   <li>The last remaining email of a user cannot be removed, and the primary email
 *       cannot be removed while it is primary.</li>
 * </ul>
 *
 * <p>All mutating operations reject users in {@link UserStatus#SUSPENDED} with
 * {@link UserSuspendedException}, and verify that the target {@code emailId}
 * belongs to the given {@code userId} (via
 * {@link UserEmailRepository#findByIdAndUserId(UUID, UUID)}) so that a caller
 * cannot mutate a foreign email by guessing its identifier.</p>
 *
 * <p>Email addresses are normalized (trimmed and lower-cased using
 * {@link Locale#ROOT}) before persistence and lookup, so callers may pass them in
 * any case. Persistence calls use {@code saveAndFlush} where the subsequent logic
 * depends on the row being visible to constraint checks.</p>
 *
 * <p>When an email is verified, this implementation opportunistically promotes
 * the user to {@link UserStatus#ACTIVE} via
 * {@link AccountVerificationService#activateIfEligible(UUID)}; the promotion rule
 * itself lives in that service so it stays consistent with other activation
 * paths.</p>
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

    /**
     * Repository used to load and validate the owning {@link User} (existence and
     * suspension status).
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
     */
    private final EmailVerificationTokens tokens;

    /**
     * Dispatches the verification email containing the issued token.
     */
    private final VerificationMailSender mailSender;

    /**
     * Applies the account-activation rule after an email is verified.
     */
    private final AccountVerificationService accountVerificationService;

    /**
     * Adds a new email address to the specified user account.
     *
     * <p>The address is normalized ({@code trim} + lower-case with
     * {@link Locale#ROOT}) and then checked against the global uniqueness
     * constraint and the per-user cap ({@value #MAX_EMAILS_PER_USER}). The record
     * is created unverified and non-primary; a verification token is issued and
     * mailed to the address. To close the race between the pre-check and the
     * insert, a {@link DataIntegrityViolationException} on
     * {@code saveAndFlush} is translated to
     * {@link UserEmailAlreadyRegisteredException}.</p>
     *
     * <p>The email is sent <em>after</em> the record has been flushed, so a
     * failure to persist never results in a token being sent for a non-existent
     * record.</p>
     *
     * @param userId the unique identifier of the user; must not be {@code null}
     * @param email  the new email address to add; must not be {@code null} or blank
     * @return a {@link UserEmailResponse} describing the newly added, unverified
     *         email; never {@code null}
     * @throws UserNotFoundException              if no user exists with {@code userId}
     * @throws UserSuspendedException             if the user is suspended
     * @throws UserEmailAlreadyRegisteredException if the address is already
     *         registered (to this or any other user)
     * @throws EmailCollectionPolicyViolationException if the user already holds
     *         {@value #MAX_EMAILS_PER_USER} emails
     */
    @Override
    public UserEmailResponse addEmail(UUID userId, String email) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new UserSuspendedException(userId);
        }

        String normalizedEmail = email.trim().toLowerCase();

        if (userEmailRepository.existsByEmail(normalizedEmail)) {
            throw new UserEmailAlreadyRegisteredException(normalizedEmail);
        }

        if (userEmailRepository.countByUserId(userId) >= 3) {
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

        String verificationToken =
                tokens.issue(userEmail.getId());

        mailSender.sendEmailVerification(
                userEmail.getEmail(),
                verificationToken
        );

        return userEmailMapper.toResponse(userEmail);
    }

    /**
     * Finds the verified owner of the given email address.
     *
     * <p>The address is normalized before lookup, so the call is case-insensitive.
     * Unverified records are filtered out: an unverified address never resolves to
     * an owner, which is required by authentication flows that map a login
     * identifier to a user.</p>
     *
     * @param email the email address to search for; must not be {@code null} or blank
     * @return an {@link Optional} containing the verified {@link User} owner if a
     *         verified record exists, otherwise {@link Optional#empty()}; never
     *         {@code null}
     */
    @Override
    public Optional<User> findVerifiedOwner(String email) {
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
     * verification link are safe.</p>
     *
     * <p>On a first successful verification, the method marks the record as
     * verified (with {@code verifiedAt}), promotes it to primary if the user has
     * no primary email yet, persists it, and then asks
     * {@link AccountVerificationService#activateIfEligible(UUID)} to promote the
     * account if the activation rule is satisfied.</p>
     *
     * @param token the verification token; must not be {@code null} or blank
     * @return a {@link UserEmailResponse} describing the email after verification;
     *         never {@code null}
     * @throws com.artelier.api.verification.exception.InvalidEmailVerificationTokenException
     *         if the token is invalid, expired, or has a malformed subject
     * @throws UserEmailNotFoundException if the token is valid but no email record
     *         exists for its subject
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
     * Sets a specific email address as the primary contact channel for the user.
     *
     * <p>The target email is loaded with an ownership-scoped lookup
     * ({@code findByIdAndUserId}), so a mismatched {@code userId}/{@code emailId}
     * pair is reported as {@link UserEmailNotFoundException} rather than mutating
     * a foreign record. The target must be verified; otherwise
     * {@link UserEmailNotVerifiedException} is thrown. Setting the already-primary
     * address as primary is idempotent and returns the current state.</p>
     *
     * <p>When a different primary exists, it is cleared before the target is
     * promoted, preserving the "at most one primary" invariant.</p>
     *
     * @param userId  the unique identifier of the user; must not be {@code null}
     * @param emailId the unique identifier of the email to promote; must not be
     *                {@code null}
     * @return a {@link UserEmailResponse} describing the email now marked primary;
     *         never {@code null}
     * @throws UserNotFoundException         if no user exists with {@code userId}
     * @throws UserSuspendedException        if the user is suspended
     * @throws UserEmailNotFoundException    if no email exists with {@code emailId}
     *         for that user
     * @throws UserEmailNotVerifiedException if the target email is not verified
     */
    @Override
    public UserEmailResponse setPrimary(UUID userId, UUID emailId) {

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
     * @param userId  the unique identifier of the user; must not be {@code null}
     * @param emailId the unique identifier of the email to remove; must not be
     *                {@code null}
     * @throws UserNotFoundException         if no user exists with {@code userId}
     * @throws UserSuspendedException        if the user is suspended
     * @throws UserEmailNotFoundException    if no email exists with {@code emailId}
     *         for that user
     * @throws EmailCollectionPolicyViolationException if the target is primary or
     *         is the last email of the user
     */
    @Override
    public void removeEmail(UUID userId, UUID emailId) {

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
}