package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a {@code User} identified by its primary key cannot be
 * resolved within the Artelier application.
 *
 * <p>Maps to {@link HttpStatus#NOT_FOUND} (HTTP 404). This exception is raised in
 * user-facing operations that require an existing {@code User} aggregate as a
 * precondition (e.g. adding an email, promoting a primary email, or removing a
 * secondary one) and the supplied {@code userId} does not correspond to any
 * persisted record. It is intentionally distinct from
 * {@link UserEmailNotFoundException} to keep the offending resource explicit in
 * API error responses and logs.</p>
 *
 * <p>The offending identifier is exposed via {@link #getUserId()} for programmatic
 * handling in {@code GlobalExceptionHandler}, tests, or audit logging.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.User
 */
public class UserNotFoundException extends ArtelierException {

    /**
     * The identifier of the user that could not be resolved.
     */
    private final UUID userId;

    /**
     * Creates a new {@code UserNotFoundException} for the specified user identifier.
     *
     * <p>The generated message follows the pattern
     * {@code "User with ID <userId> not found"}, preserving the wording already used
     * by the existing service layer to keep error responses stable for clients.</p>
     *
     * @param userId the identifier of the missing user; must not be {@code null}
     */
    public UserNotFoundException(UUID userId) {
        super(
                "User with ID " + userId + " not found",
                HttpStatus.NOT_FOUND,
                cause);
        this.userId = userId;
    }

    /**
     * Returns the identifier of the user that could not be resolved.
     *
     * @return the offending user identifier
     */
    public UUID getUserId() {
        return userId;
    }
}