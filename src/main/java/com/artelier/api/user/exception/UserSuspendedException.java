package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a state-mutating operation is attempted on a {@code User}
 * whose status is {@code SUSPENDED}.
 *
 * <p>Maps to {@link HttpStatus#FORBIDDEN} (HTTP 403). Suspension is a deliberate
 * administrative action that freezes the account; any attempt by the account owner
 * (or any caller acting on their behalf) to mutate email state must be rejected
 * even though the identity is authenticated. This exception makes that intent
 * explicit and distinct from a plain permission error.</p>
 *
 * <p>The offending identifier is exposed via {@link #getUserId()} for programmatic
 * handling.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.enums.UserStatus#SUSPENDED
 */
public class UserSuspendedException extends ArtelierException {

    /**
     * The identifier of the suspended user.
     */
    private final UUID userId;

    /**
     * Creates a new {@code UserSuspendedException} for the specified suspended user.
     *
     * <p>The generated message follows the pattern
     * {@code "User with ID <userId> is suspended"}, preserving the wording already
     * used by the existing service layer.</p>
     *
     * @param userId the identifier of the suspended user; must not be {@code null}
     */
    public UserSuspendedException(UUID userId) {
        super(
                "User with ID " + userId + " is suspended",
                HttpStatus.FORBIDDEN,
                cause);
        this.userId = userId;
    }

    /**
     * Returns the identifier of the suspended user.
     *
     * @return the offending user identifier
     */
    public UUID getUserId() {
        return userId;
    }
}