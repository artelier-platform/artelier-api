package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when attempting to register an email address that already
 * exists in the system, regardless of which user owns it.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). Email addresses are
 * globally unique in Artelier (see the {@code users_emails} unique constraint),
 * so a duplicate is a state conflict rather than a validation error. This
 * exception is thrown both from pre-insertion checks and from the
 * {@code DataIntegrityViolationException} fallback that guards against race
 * conditions during concurrent registrations.</p>
 *
 * <p>The conflicting address is exposed via {@link #getEmail()} for
 * programmatic handling.</p>
 *
 * @see ArtelierException
 * @see org.springframework.dao.DataIntegrityViolationException
 */
@Getter
public class UserEmailAlreadyRegisteredException extends ArtelierException {

    /**
     * The email address that is already registered.
     */
    private final String email;

    /**
     * Creates a {@code UserEmailAlreadyRegisteredException} for the specified
     * address.
     *
     * @param email the duplicate address; must not be {@code null}
     * @return a new {@code UserEmailAlreadyRegisteredException} with HTTP 409
     */
    public static UserEmailAlreadyRegisteredException of(String email) {
        return new UserEmailAlreadyRegisteredException(email, null);
    }

    /**
     * Creates a {@code UserEmailAlreadyRegisteredException} for the specified
     * address, chaining an underlying cause.
     *
     * @param email the duplicate address; must not be {@code null}
     * @param cause the underlying cause; may be {@code null}
     * @return a new {@code UserEmailAlreadyRegisteredException} with HTTP 409
     */
    public static UserEmailAlreadyRegisteredException of(String email, Throwable cause) {
        return new UserEmailAlreadyRegisteredException(email, cause);
    }

    /**
     * Creates a new {@code UserEmailAlreadyRegisteredException} for the
     * specified address, chaining an underlying cause.
     *
     * <p>The generated message follows the pattern
     * {@code "Email <email> is already registered"}, preserving the wording used
     * by the existing service layer.</p>
     *
     * @param email the duplicate address; must not be {@code null}
     * @param cause the underlying cause; may be {@code null}
     */
    private UserEmailAlreadyRegisteredException(String email, Throwable cause) {
        super(
                "Email " + email + " is already registered",
                HttpStatus.CONFLICT,
                cause);
        this.email = email;
    }
}