package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a registration attempt uses a username that is already
 * taken by an existing {@code User}.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). Usernames are globally
 * unique in Artelier and serve as the primary credential during authentication,
 * so a collision is a state conflict with an existing identity rather than a
 * malformed request. This exception is intentionally distinct from
 * {@code UserEmailAlreadyRegisteredException} because it concerns an
 * authentication-credential invariant rather than a secondary contact-email
 * invariant.</p>
 *
 * <p>Username comparisons are performed case-insensitively by the caller
 * ({@code UserRepository#findByUsernameIgnoreCase}), reflecting that Artelier
 * treats {@code "Alice"} and {@code "alice"} as the same credential. The raw
 * value supplied by the client is preserved via Lombok {@code @Getter}
 * ({@link #getUsername()}) for logging and auditing; it is <strong>not</strong>
 * echoed literally in the message so client-facing wording remains stable and
 * i18n-friendly.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.repository.UserRepository#findByUsernameIgnoreCase(String)
 */
@Getter
public class UsernameAlreadyTakenException extends ArtelierException {

    /**
     * The username that is already taken, as supplied by the client.
     */
    private final String username;

    /**
     * Creates a {@code UsernameAlreadyTakenException} for the specified
     * username.
     *
     * @param username the conflicting username; must not be {@code null}
     * @return a new {@code UsernameAlreadyTakenException} with HTTP 409
     */
    public static UsernameAlreadyTakenException of(String username) {
        return new UsernameAlreadyTakenException(username, null);
    }

    /**
     * Creates a {@code UsernameAlreadyTakenException} for the specified
     * username, chaining an underlying cause.
     *
     * @param username the conflicting username; must not be {@code null}
     * @param cause    the underlying cause; may be {@code null}
     * @return a new {@code UsernameAlreadyTakenException} with HTTP 409
     */
    public static UsernameAlreadyTakenException of(String username, Throwable cause) {
        return new UsernameAlreadyTakenException(username, cause);
    }

    /**
     * Creates a new {@code UsernameAlreadyTakenException} for the specified
     * username, chaining an underlying cause.
     *
     * <p>The generated message is {@code "Username is already taken."},
     * preserving existing registration-flow wording for stable client API
     * responses.</p>
     *
     * @param username the conflicting username; must not be {@code null}
     * @param cause    the underlying cause; may be {@code null}
     */
    private UsernameAlreadyTakenException(String username, Throwable cause) {
        super(
                "Username is already taken.",
                HttpStatus.CONFLICT,
                cause);
        this.username = username;
    }
}