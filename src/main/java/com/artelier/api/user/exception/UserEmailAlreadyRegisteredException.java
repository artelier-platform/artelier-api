package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when attempting to register an email address that already
 * exists in the system, regardless of which user owns it.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). Email addresses are globally
 * unique in Artelier (see the {@code users_emails} unique constraint), so a
 * duplicate is a state conflict rather than a validation error. This exception is
 * raised both by the pre-insert existence check and by the
 * {@code DataIntegrityViolationException} fallback that guards against race
 * conditions between concurrent registrations.</p>
 *
 * <p>The offending address is exposed via {@link #getEmail()} for programmatic
 * handling.</p>
 *
 * @see ArtelierException
 * @see org.springframework.dao.DataIntegrityViolationException
 */
public class UserEmailAlreadyRegisteredException extends ArtelierException {

    /**
     * The email address that is already registered.
     */
    private final String email;

    /**
     * Creates a new {@code UserEmailAlreadyRegisteredException} for the specified address.
     *
     * <p>The generated message follows the pattern
     * {@code "Email <email> is already registered"}, preserving the wording used by
     * the existing service layer.</p>
     *
     * @param email the duplicated email address; must not be {@code null}
     */
    public UserEmailAlreadyRegisteredException(String email) {
        super(
                "Email " + email + " is already registered",
                HttpStatus.CONFLICT,
                cause);
        this.email = email;
    }

    /**
     * Returns the email address that is already registered.
     *
     * @return the duplicated email address
     */
    public String getEmail() {
        return email;
    }
}