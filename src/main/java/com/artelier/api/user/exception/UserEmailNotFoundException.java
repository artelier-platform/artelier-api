package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a {@code UserEmail} record cannot be resolved, either
 * by address (during recipient/owner resolution) or by primary key scoped to
 * a specific owner.
 *
 * <p>Maps to {@link HttpStatus#NOT_FOUND} (HTTP 404). Factory methods support
 * three lookup modes:</p>
 * <ul>
 *   <li><b>By address</b> — for flows that resolve a user or owner from an email
 *       address ({@link #byAddress(String)}).</li>
 *   <li><b>By ID scoped to an owner</b> — for flows operating on a specific email
 *       record owned by a given user, where both {@code emailId} and {@code userId}
 *       are known ({@link #byIdAndUserId(UUID, UUID)}).
 *       This avoids leaking whether an email exists when it belongs to another user.</li>
 *   <li><b>By ID without an owner scope</b> — for flows that resolve an email
 *       directly by ID (such as token-based verification) where ownership is not
 *       a precondition ({@link #byId(UUID)}).</li>
 * </ul>
 *
 * <p>The target identifiers are exposed via Lombok {@code @Getter} accessors
 * ({@link #getEmail()}, {@link #getEmailId()}, and {@link #getUserId()}) for
 * programmatic inspection.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.UserEmail
 */
@Getter
public class UserEmailNotFoundException extends ArtelierException {

    /**
     * The email address that could not be resolved when looking up by address.
     * {@code null} when looking up by identifier.
     */
    private final String email;

    /**
     * The email identifier that could not be resolved when looking up by ID.
     * {@code null} when looking up by address.
     */
    private final UUID emailId;

    /**
     * The expected owner identifier when the lookup was scoped to a user.
     * {@code null} when unscoped or when looking up by address.
     */
    private final UUID userId;

    /**
     * Creates a {@code UserEmailNotFoundException} for an unresolved email
     * address.
     *
     * <p>The message follows {@code "Email not found: <email>"}.</p>
     *
     * @param email the email address that was not found; must not be {@code null}
     * @return a new {@code UserEmailNotFoundException} with HTTP 404
     */
    public static UserEmailNotFoundException byAddress(String email) {
        return new UserEmailNotFoundException(email, null, null);
    }

    /**
     * Creates a {@code UserEmailNotFoundException} for an email ID that does
     * not exist or does not belong to the specified user.
     *
     * <p>The message follows
     * {@code "Email with ID <emailId> not found for user with ID <userId>"}.</p>
     *
     * @param emailId the missing email identifier; must not be {@code null}
     * @param userId  the expected owner identifier; must not be {@code null}
     * @return a new {@code UserEmailNotFoundException} with HTTP 404
     */
    public static UserEmailNotFoundException byIdAndUserId(UUID emailId, UUID userId) {
        return new UserEmailNotFoundException(null, emailId, userId);
    }

    /**
     * Creates a {@code UserEmailNotFoundException} for an unresolved email ID
     * without scoping to a user.
     *
     * <p>The message follows {@code "Email with ID <emailId> not found"}.</p>
     *
     * @param emailId the missing email identifier; must not be {@code null}
     * @return a new {@code UserEmailNotFoundException} with HTTP 404
     */
    public static UserEmailNotFoundException byId(UUID emailId) {
        return new UserEmailNotFoundException(null, emailId, null);
    }

    /**
     * Creates a {@code UserEmailNotFoundException} with the given lookup
     * attributes.
     *
     * @param email   the missing email address, or {@code null} for ID lookups
     * @param emailId the missing email ID, or {@code null} for address lookups
     * @param userId  the expected owner ID, or {@code null} when unscoped
     */
    private UserEmailNotFoundException(String email, UUID emailId, UUID userId) {
        super(buildMessage(email, emailId, userId), HttpStatus.NOT_FOUND, null);
        this.email = email;
        this.emailId = emailId;
        this.userId = userId;
    }

    /**
     * Formats the detail message according to which lookup fields are present.
     *
     * @param email   the missing email address, if any
     * @param emailId the missing email ID, if any
     * @param userId  the expected owner ID, if any
     * @return the formatted detail message
     */
    private static String buildMessage(String email, UUID emailId, UUID userId) {
        if (email != null) {
            return "Email not found: " + email;
        }
        if (userId != null) {
            return "Email with ID " + emailId + " not found for user with ID " + userId;
        }
        return "Email with ID " + emailId + " not found";
    }
}