package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a {@code UserEmail} record cannot be resolved, either by
 * its address (during recipient resolution) or by its primary key scoped to a
 * specific owner.
 *
 * <p>Maps to {@link HttpStatus#NOT_FOUND} (HTTP 404). Two construction strategies
 * are provided:</p>
 * <ul>
 *   <li><b>By address</b> — for flows that resolve a username or owner from a
 *       raw email address ({@link #UserEmailNotFoundException(String)}).</li>
 *   <li><b>By identifier scoped to owner</b> — for flows that operate on a
 *       specific email resource owned by a given user, where both the email
 *       identifier and the owning user identifier are known
 *       ({@link #UserEmailNotFoundException(UUID, UUID)}). This prevents leaking
 *       whether a given email exists at all when it belongs to another user.</li>
 * </ul>
 *
 * <p>The offending identifiers are exposed via {@link #getEmail()} and
 * {@link #getEmailId()} / {@link #getUserId()} for programmatic handling.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.UserEmail
 */
public class UserEmailNotFoundException extends ArtelierException {

    /**
     * The email address that could not be resolved, when the lookup was by address.
     * {@code null} when the lookup was by identifier.
     */
    private final String email;

    /**
     * The identifier of the email that could not be resolved, when the lookup was by ID.
     * {@code null} when the lookup was by address.
     */
    private final UUID emailId;

    /**
     * The identifier of the owning user, when the lookup was scoped to an owner.
     * {@code null} when the lookup was by address.
     */
    private final UUID userId;

    /**
     * Creates a new {@code UserEmailNotFoundException} for an unresolved email address.
     *
     * <p>The generated message follows the pattern {@code "Email no encontrado: <email>"},
     * preserving the wording used by the existing recipient-resolution flow.</p>
     *
     * @param email the email address that was not found; must not be {@code null}
     */
    public UserEmailNotFoundException(String email) {
        super(
                "Email no encontrado: " + email,
                HttpStatus.NOT_FOUND,
                cause);
        this.email = email;
        this.emailId = null;
        this.userId = null;
    }

    /**
     * Creates a new {@code UserEmailNotFoundException} for an email identifier that
     * does not exist or does not belong to the specified user.
     *
     * <p>The generated message follows the pattern
     * {@code "Email with ID <emailId> not found for user with ID <userId>"}, preserving
     * the wording used by the existing service layer.</p>
     *
     * @param emailId the identifier of the missing email; must not be {@code null}
     * @param userId  the identifier of the expected owner; must not be {@code null}
     */
    public UserEmailNotFoundException(UUID emailId, UUID userId) {
        super(
                "Email with ID " + emailId + " not found for user with ID " + userId,
                HttpStatus.NOT_FOUND,
                cause);
        this.email = null;
        this.emailId = emailId;
        this.userId = userId;
    }

    /**
     * Creates a new {@code UserEmailNotFoundException} for an unresolved email
     * identifier, without an owning-user scope.
     *
     * <p>Used by flows that resolve an email directly by ID (e.g. token-based
     * verification) where the owner is not a precondition. The generated message
     * follows the pattern {@code "Email with ID <emailId> not found"}.</p>
     *
     * @param emailId the identifier of the missing email; must not be {@code null}
     */
    public UserEmailNotFoundException(UUID emailId) {
        super(
                "Email with ID " + emailId + " not found",
                HttpStatus.NOT_FOUND,
                cause);
        this.email = null;
        this.emailId = emailId;
        this.userId = null;
    }

    /**
     * Returns the email address that could not be resolved, if the lookup was by address.
     *
     * @return the offending email address, or {@code null} for identifier-based lookups
     */
    public String getEmail() {
        return email;
    }

    /**
     * Returns the identifier of the email that could not be resolved, if the lookup was by ID.
     *
     * @return the offending email identifier, or {@code null} for address-based lookups
     */
    public UUID getEmailId() {
        return emailId;
    }

    /**
     * Returns the identifier of the owning user, if the lookup was scoped to an owner.
     *
     * @return the expected owner identifier, or {@code null} when not scoped
     */
    public UUID getUserId() {
        return userId;
    }
}