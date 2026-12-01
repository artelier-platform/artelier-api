package com.artelier.api.auth.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a registration attempt uses a username that is already
 * taken by an existing {@code User}.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). Usernames are globally unique
 * in Artelier and are the primary credential used during authentication, so a
 * collision is a state conflict with an existing identity rather than a malformed
 * request. This exception is intentionally distinct from
 * {@code UserEmailAlreadyRegisteredException} (which lives in the {@code user}
 * domain) because it concerns an authentication invariant, not a user-profile
 * resource invariant.</p>
 *
 * <p>Username comparison is performed case-insensitively by the caller
 * ({@code UserRepository#findByUsernameIgnoreCase}), reflecting the fact that
 * Artelier treats {@code "Alice"} and {@code "alice"} as the same credential.
 * The raw value supplied by the client is preserved via {@link #getUsername()}
 * for logging and audit purposes; it is <strong>not</strong> echoed verbatim in
 * the message to keep the client-facing wording stable and locale-friendly.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.repository.UserRepository#findByUsernameIgnoreCase(String)
 */
public class UsernameAlreadyTakenException extends ArtelierException {

    /**
     * The username that is already taken, as supplied by the client.
     */
    private final String username;

    /**
     * Creates a new {@code UsernameAlreadyTakenException} for the specified username.
     *
     * <p>The generated message follows the pattern
     * {@code "Username is already taken."}, preserving the wording already used by
     * the existing registration flow to keep API error responses stable for
     * clients.</p>
     *
     * @param username the conflicting username; must not be {@code null}
     */
    public UsernameAlreadyTakenException(String username) {
        super(
                "Username is already taken.",
                HttpStatus.CONFLICT,
                cause);
        this.username = username;
    }

    /**
     * Returns the username that is already taken.
     *
     * @return the conflicting username
     */
    public String getUsername() {
        return username;
    }
}