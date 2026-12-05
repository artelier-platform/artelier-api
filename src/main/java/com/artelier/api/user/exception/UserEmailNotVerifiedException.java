package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when an operation requires a verified {@code UserEmail}
 * record, but the target address has not completed verification yet.
 *
 * <p>Maps to {@link HttpStatus#CONFLICT} (HTTP 409). Verification is a state
 * transition on the resource; operating on an unverified email (for example,
 * promoting it to primary) conflicts with the current resource state rather
 * than request syntax, making {@code 409} more accurate than {@code 400} or
 * {@code 403}.</p>
 *
 * <p>The target identifier is exposed via Lombok {@code @Getter}
 * ({@link #getEmailId()}) for programmatic inspection.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.UserEmail#isVerified()
 */
@Getter
public class UserEmailNotVerifiedException extends ArtelierException {

    /**
     * Identifier of the email address that is not verified.
     */
    private final UUID emailId;

    /**
     * Creates a {@code UserEmailNotVerifiedException} for the specified email
     * identifier.
     *
     * @param emailId the unverified email identifier; must not be {@code null}
     * @return a new {@code UserEmailNotVerifiedException} with HTTP 409
     */
    public static UserEmailNotVerifiedException of(UUID emailId) {
        return new UserEmailNotVerifiedException(emailId, null);
    }

    /**
     * Creates a {@code UserEmailNotVerifiedException} for the specified email
     * identifier, chaining an underlying cause.
     *
     * @param emailId the unverified email identifier; must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code UserEmailNotVerifiedException} with HTTP 409
     */
    public static UserEmailNotVerifiedException of(UUID emailId, Throwable cause) {
        return new UserEmailNotVerifiedException(emailId, cause);
    }

    /**
     * Creates a new {@code UserEmailNotVerifiedException} for the specified
     * email identifier, chaining an underlying cause.
     *
     * <p>The generated message follows
     * {@code "Email with ID <emailId> is not verified"}, preserving existing
     * service-layer wording.</p>
     *
     * @param emailId the unverified email identifier; must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     */
    private UserEmailNotVerifiedException(UUID emailId, Throwable cause) {
        super(
                "Email with ID " + emailId + " is not verified",
                HttpStatus.CONFLICT,
                cause);
        this.emailId = emailId;
    }
}