package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a {@code User} identified by its primary key cannot be
 * resolved within the Artelier application.
 *
 * <p>Maps to {@link HttpStatus#NOT_FOUND} (HTTP 404). This exception is thrown
 * during user-scoped operations that require an existing {@code User} aggregate
 * as a precondition (such as adding an email, promoting a primary email, or
 * removing a secondary email) when the supplied {@code userId} does not match
 * any persisted record. It is intentionally distinct from
 * {@link UserEmailNotFoundException} to keep the missing resource explicit in
 * API error responses and logs.</p>
 *
 * <p>The missing identifier is exposed via Lombok {@code @Getter}
 * ({@link #getUserId()}) for programmatic inspection in the global exception
 * handler, tests, or audit logging.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.User
 */
@Getter
public class UserNotFoundException extends ArtelierException {

    /**
     * Identifier of the user that could not be resolved.
     */
    private final UUID userId;

    /**
     * Creates a {@code UserNotFoundException} for the specified user
     * identifier.
     *
     * @param userId the missing user identifier; must not be {@code null}
     * @return a new {@code UserNotFoundException} with HTTP 404
     */
    public static UserNotFoundException of(UUID userId) {
        return new UserNotFoundException(userId, null);
    }

    /**
     * Creates a {@code UserNotFoundException} for the specified user
     * identifier, chaining an underlying cause.
     *
     * @param userId the missing user identifier; must not be {@code null}
     * @param cause  the underlying cause; may be {@code null}
     * @return a new {@code UserNotFoundException} with HTTP 404
     */
    public static UserNotFoundException of(UUID userId, Throwable cause) {
        return new UserNotFoundException(userId, cause);
    }

    /**
     * Creates a new {@code UserNotFoundException} for the specified user
     * identifier, chaining an underlying cause.
     *
     * <p>The generated message follows {@code "User with ID <userId> not found"},
     * preserving existing service-layer wording for stable client error
     * responses.</p>
     *
     * @param userId the missing user identifier; must not be {@code null}
     * @param cause  the underlying cause; may be {@code null}
     */
    private UserNotFoundException(UUID userId, Throwable cause) {
        super(
                "User with ID " + userId + " not found",
                HttpStatus.NOT_FOUND,
                cause);
        this.userId = userId;
    }
}