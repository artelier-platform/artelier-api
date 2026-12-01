package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when an operation requires a verified {@code UserEmail} but the
 * target record has not yet completed verification.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). Verification is a state
 * transition on the resource; attempting to operate on an unverified email (for
 * example, promoting it to primary) conflicts with the resource's current state
 * rather than with the request's syntax, so {@code 409} is the correct semantic
 * (as opposed to {@code 400} or {@code 403}).</p>
 *
 * <p>The offending identifier is exposed via {@link #getEmailId()} for programmatic
 * handling.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.UserEmail#isVerified()
 */
public class UserEmailNotVerifiedException extends ArtelierException {

    /**
     * The identifier of the email that is not verified.
     */
    private final UUID emailId;

    /**
     * Creates a new {@code UserEmailNotVerifiedException} for the specified email.
     *
     * <p>The generated message follows the pattern
     * {@code "Email with ID <emailId> is not verified"}, preserving the wording used
     * by the existing service layer.</p>
     *
     * @param emailId the identifier of the unverified email; must not be {@code null}
     */
    public UserEmailNotVerifiedException(UUID emailId) {
        super(
                "Email with ID " + emailId + " is not verified",
                HttpStatus.CONFLICT,
                cause);
        this.emailId = emailId;
    }

    /**
     * Returns the identifier of the email that is not verified.
     *
     * @return the offending email identifier
     */
    public UUID getEmailId() {
        return emailId;
    }
}