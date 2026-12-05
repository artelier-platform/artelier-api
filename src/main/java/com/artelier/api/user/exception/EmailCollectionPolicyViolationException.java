package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when an operation would violate a business invariant
 * governing a {@code User} account's email collection.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). The invariants enforced
 * by Artelier are:</p>
 * <ul>
 *   <li>{@link Reason#MAX_EMAILS_REACHED} — a user may own at most
 *       {@code MAX_EMAILS_PER_USER} email addresses.</li>
 *   <li>{@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE} — the primary email address
 *       cannot be removed; it must first be demoted by promoting another
 *       verified address.</li>
 *   <li>{@link Reason#LAST_EMAIL_NOT_REMOVABLE} — a user must retain at least
 *       one email address at all times.</li>
 * </ul>
 *
 * <p>Grouping these rules under a single exception keeps the service layer
 * expressive (one {@code throw} per rule) and allows the global exception
 * handler to discriminate by {@link #getReason()} when producing error codes
 * or i18n keys. Message wording matches existing API responses.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.service.impl.UserEmailServiceImpl
 */
@Getter
public class EmailCollectionPolicyViolationException extends ArtelierException {

    /**
     * Enumerates the specific business invariant that was violated.
     */
    public enum Reason {

        /**
         * The user already holds the maximum allowed number of email addresses.
         */
        MAX_EMAILS_REACHED,

        /**
         * The target email for removal is the user's primary address.
         */
        PRIMARY_EMAIL_NOT_REMOVABLE,

        /**
         * The target email for removal is the user's last remaining address.
         */
        LAST_EMAIL_NOT_REMOVABLE
    }

    /**
     * The specific invariant that was violated.
     */
    private final Reason reason;

    /**
     * Identifier of the user whose email collection was affected.
     */
    private final UUID userId;

    /**
     * Identifier of the email involved in the violation, when applicable.
     * It is {@code null} for {@link Reason#MAX_EMAILS_REACHED}, which is not
     * tied to a specific existing email record.
     */
    private final UUID emailId;

    /**
     * Creates a violation for {@link Reason#MAX_EMAILS_REACHED}.
     *
     * @param userId the user that reached the cap; must not be {@code null}
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException maxEmailsReached(UUID userId) {
        return new EmailCollectionPolicyViolationException(Reason.MAX_EMAILS_REACHED, userId, null, null);
    }

    /**
     * Creates a violation for {@link Reason#MAX_EMAILS_REACHED}, chaining an
     * underlying cause.
     *
     * @param userId the user that reached the cap; must not be {@code null}
     * @param cause  the underlying cause; may be {@code null}
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException maxEmailsReached(UUID userId, Throwable cause) {
        return new EmailCollectionPolicyViolationException(Reason.MAX_EMAILS_REACHED, userId, null, cause);
    }

    /**
     * Creates a violation for {@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE}.
     *
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the primary email that cannot be removed; must not be {@code null}
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException primaryEmailNotRemovable(UUID userId, UUID emailId) {
        return new EmailCollectionPolicyViolationException(Reason.PRIMARY_EMAIL_NOT_REMOVABLE, userId, emailId, null);
    }

    /**
     * Creates a violation for {@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE},
     * chaining an underlying cause.
     *
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the primary email that cannot be removed; must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException primaryEmailNotRemovable(
            UUID userId, UUID emailId, Throwable cause) {
        return new EmailCollectionPolicyViolationException(Reason.PRIMARY_EMAIL_NOT_REMOVABLE, userId, emailId, cause);
    }

    /**
     * Creates a violation for {@link Reason#LAST_EMAIL_NOT_REMOVABLE}.
     *
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the last email that cannot be removed; may be {@code null}
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException lastEmailNotRemovable(UUID userId, UUID emailId) {
        return new EmailCollectionPolicyViolationException(Reason.LAST_EMAIL_NOT_REMOVABLE, userId, emailId, null);
    }

    /**
     * Creates a violation for {@link Reason#LAST_EMAIL_NOT_REMOVABLE},
     * chaining an underlying cause.
     *
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the last email that cannot be removed; may be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException lastEmailNotRemovable(
            UUID userId, UUID emailId, Throwable cause) {
        return new EmailCollectionPolicyViolationException(Reason.LAST_EMAIL_NOT_REMOVABLE, userId, emailId, cause);
    }

    /**
     * Creates a violation for the specified invariant and identifiers.
     *
     * <p>Message templates by reason:</p>
     * <ul>
     *   <li>{@link Reason#MAX_EMAILS_REACHED} —
     *       {@code "User with ID <userId> has reached the maximum number of emails"}</li>
     *   <li>{@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE} —
     *       {@code "Cannot remove primary email with ID <emailId>"}</li>
     *   <li>{@link Reason#LAST_EMAIL_NOT_REMOVABLE} —
     *       {@code "User with ID <userId> must have at least one email"}</li>
     * </ul>
     *
     * @param reason  the violated invariant; must not be {@code null}
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the affected email; may be {@code null} when not applicable
     * @return a new {@code EmailCollectionPolicyViolationException} with HTTP 409
     */
    public static EmailCollectionPolicyViolationException of(Reason reason, UUID userId, UUID emailId) {
        return new EmailCollectionPolicyViolationException(reason, userId, emailId, null);
    }

    /**
     * Creates a new violation for the specified invariant and identifiers,
     * chaining an underlying cause.
     *
     * @param reason  the violated invariant; must not be {@code null}
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the affected email; may be {@code null} when not applicable
     * @param cause   the underlying cause; may be {@code null}
     */
    private EmailCollectionPolicyViolationException(Reason reason, UUID userId, UUID emailId, Throwable cause) {
        super(buildMessage(reason, userId, emailId), HttpStatus.CONFLICT, cause);
        this.reason = reason;
        this.userId = userId;
        this.emailId = emailId;
    }

    /**
     * Builds the detail message for a given invariant violation.
     *
     * @param reason  the violated invariant
     * @param userId  the affected user
     * @param emailId the affected email, possibly {@code null}
     * @return the formatted detail message
     */
    private static String buildMessage(Reason reason, UUID userId, UUID emailId) {
        return switch (reason) {
            case PRIMARY_EMAIL_NOT_REMOVABLE ->
                    "Cannot remove primary email with ID " + emailId;
            case LAST_EMAIL_NOT_REMOVABLE ->
                    "User with ID " + userId + " must have at least one email";
            case MAX_EMAILS_REACHED ->
                    "User with ID " + userId + " has reached the maximum number of emails";
        };
    }
}