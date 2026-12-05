package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a state-mutating operation is attempted on a
 * {@code User} whose status is {@code SUSPENDED}.
 *
 * <p>Maps to {@link HttpStatus#FORBIDDEN} (HTTP 403). Suspension is a
 * deliberate administrative action that freezes the account; any attempt by
 * the owner (or a caller acting on their behalf) to mutate email state must be
 * rejected even when the identity is authenticated. This exception makes that
 * intent explicit and distinguishes it from a generic permission error.</p>
 *
 * <p>The target identifier is exposed via Lombok {@code @Getter}
 * ({@link #getUserId()}) for programmatic inspection.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.enums.UserStatus#SUSPENDED
 */
@Getter
public class UserSuspendedException extends ArtelierException {

    /**
     * Identifier of the suspended user.
     */
    private final UUID userId;

    /**
     * Creates a {@code UserSuspendedException} for the specified suspended
     * user identifier.
     *
     * @param userId the suspended user identifier; must not be {@code null}
     * @return a new {@code UserSuspendedException} with HTTP 403
     */
    public static UserSuspendedException of(UUID userId) {
        return new UserSuspendedException(userId, null);
    }

    /**
     * Creates a {@code UserSuspendedException} for the specified suspended
     * user identifier, chaining an underlying cause.
     *
     * @param userId the suspended user identifier; must not be {@code null}
     * @param cause  the underlying cause; may be {@code null}
     * @return a new {@code UserSuspendedException} with HTTP 403
     */
    public static UserSuspendedException of(UUID userId, Throwable cause) {
        return new UserSuspendedException(userId, cause);
    }

    /**
     * Creates a new {@code UserSuspendedException} for the specified suspended
     * user identifier, chaining an underlying cause.
     *
     * <p>The generated message follows
     * {@code "User with ID <userId> is suspended"}, preserving existing
     * service-layer wording.</p>
     *
     * @param userId the suspended user identifier; must not be {@code null}
     * @param cause  the underlying cause; may be {@code null}
     */
    private UserSuspendedException(UUID userId, Throwable cause) {
        super(
                "User with ID " + userId + " is suspended",
                HttpStatus.FORBIDDEN,
                cause);
        this.userId = userId;
    }
}