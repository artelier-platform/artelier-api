package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when an operation would violate a business invariant governing
 * the collection of emails owned by a {@code User}.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). The invariants enforced by
 * Artelier are:</p>
 * <ul>
 *   <li>{@link Reason#MAX_EMAILS_REACHED} — a user may own at most
 *       {@code MAX_EMAILS_PER_USER} addresses.</li>
 *   <li>{@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE} — the primary address cannot be
 *       deleted; it must first be demoted by promoting another verified address.</li>
 *   <li>{@link Reason#LAST_EMAIL_NOT_REMOVABLE} — a user must retain at least one
 *       address at all times.</li>
 * </ul>
 *
 * <p>Grouping these under a single exception type keeps the service layer
 * expressive (one {@code throw} per rule) while allowing
 * {@code GlobalExceptionHandler} to discriminate by {@link #getReason()} when
 * generating client-facing error codes or i18n keys. The message wording matches
 * the pre-existing strings used by the service to keep API responses stable.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.service.impl.UserEmailServiceImpl
 */
public class EmailCollectionPolicyViolationException extends ArtelierException {

    /**
     * Enumerates the specific business invariant that was violated.
     */
    public enum Reason {

        /**
         * The user already owns the maximum number of allowed email addresses.
         */
        MAX_EMAILS_REACHED,

        /**
         * The email targeted for removal is the user's primary address.
         */
        PRIMARY_EMAIL_NOT_REMOVABLE,

        /**
         * The email targeted for removal is the user's last remaining address.
         */
        LAST_EMAIL_NOT_REMOVABLE
    }

    /**
     * The specific invariant that was violated.
     */
    private final Reason reason;

    /**
     * The identifier of the user whose email collection was affected.
     */
    private final UUID userId;

    /**
     * The identifier of the email involved in the violation, when applicable.
     * {@code null} for {@link Reason#MAX_EMAILS_REACHED}, which is not tied to a
     * specific existing address.
     */
    private final UUID emailId;

    /**
     * Creates a new violation for the {@link Reason#MAX_EMAILS_REACHED} invariant.
     *
     * @param userId the user that reached the cap; must not be {@code null}
     */
    public EmailCollectionPolicyViolationException(UUID userId) {
        super(
                "User with ID " + userId + " has reached the maximum number of emails",
                HttpStatus.CONFLICT,
                cause);
        this.reason = Reason.MAX_EMAILS_REACHED;
        this.userId = userId;
        this.emailId = null;
    }

    /**
     * Creates a new violation for the specified invariant and identifiers.
     *
     * <p>Message templates per reason:</p>
     * <ul>
     *   <li>{@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE} —
     *       {@code "Cannot remove primary email with ID <emailId>"}</li>
     *   <li>{@link Reason#LAST_EMAIL_NOT_REMOVABLE} —
     *       {@code "User with ID <userId> must have at least one email"}</li>
     * </ul>
     *
     * @param reason  the violated invariant; must not be {@code null}
     * @param userId  the affected user; must not be {@code null}
     * @param emailId the affected email; may be {@code null} when not applicable
     */
    public EmailCollectionPolicyViolationException(Reason reason, UUID userId, UUID emailId) {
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

    /**
     * Returns the specific invariant that was violated.
     *
     * @return the violated reason
     */
    public Reason getReason() {
        return reason;
    }

    /**
     * Returns the identifier of the user whose email collection was affected.
     *
     * @return the affected user identifier
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Returns the identifier of the email involved in the violation, if applicable.
     *
     * @return the affected email identifier, or {@code null}
     */
    public UUID getEmailId() {
        return emailId;
    }
}