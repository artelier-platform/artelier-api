package com.artelier.api.verification.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import lombok.NonNull;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an email verification token cannot be validated or parsed.
 *
 * <p>Maps to {@link HttpStatus#BAD_REQUEST} (HTTP 400). A malformed, tampered,
 * expired, or otherwise unparseable verification token is a client-side problem:
 * the token was either corrupted in transit, crafted maliciously, or its lifetime
 * has elapsed. This is distinct from an authentication failure on an established
 * session (which would be {@code 401}) because no session exists yet. The caller
 * is presenting a one-shot token to complete a verification step, and the token
 * itself is the subject of the failure.</p>
 *
 * <p>This exception decouples the Artelier domain from the underlying JWT library
 * ({@code io.jsonwebtoken}). The infrastructure implementation
 * ({@link com.artelier.api.verification.service.impl.EmailVerificationTokensImpl})
 * wraps any {@code JwtException} raised by the library into this domain exception.
 * As a result, business services such as
 * {@link com.artelier.api.user.service.impl.UserEmailServiceImpl#verifyEmail(String)}
 * remain agnostic of the token format and library in use.</p>
 *
 * <p>No token material is stored or exposed by this exception. The raw token is a
 * bearer credential and must never be logged or echoed in API responses. Only the
 * failure reason (via {@link #getReason()}) is preserved for diagnostics.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.verification.service.EmailVerificationTokens#parse(String)
 */
@Getter
public class InvalidEmailVerificationTokenException extends ArtelierException {

    /**
     * Enumerates the possible causes of an email verification token failure.
     */
    public enum Reason {

        /**
         * The token failed signature validation, is structurally malformed, or has expired.
         */
        INVALID_OR_EXPIRED,

        /**
         * The token signature is valid but its subject is not a well-formed UUID.
         */
        MALFORMED_SUBJECT
    }

    /**
     * The specific reason the token was rejected.
     * <p>Exposed via Lombok-generated {@code getReason()}.</p>
     */
    private final Reason reason;

    /**
     * Creates a new {@code InvalidEmailVerificationTokenException} for an invalid
     * or expired token.
     *
     * @return a new {@code InvalidEmailVerificationTokenException} with {@link Reason#INVALID_OR_EXPIRED}
     */
    public static InvalidEmailVerificationTokenException invalidOrExpired() {
        return new InvalidEmailVerificationTokenException(Reason.INVALID_OR_EXPIRED, null);
    }

    /**
     * Creates a new {@code InvalidEmailVerificationTokenException} for an invalid
     * or expired token with an underlying cause.
     *
     * @param cause the underlying library exception; may be {@code null}
     * @return a new {@code InvalidEmailVerificationTokenException} with {@link Reason#INVALID_OR_EXPIRED}
     */
    public static InvalidEmailVerificationTokenException invalidOrExpired(Throwable cause) {
        return new InvalidEmailVerificationTokenException(Reason.INVALID_OR_EXPIRED, cause);
    }

    /**
     * Creates a new {@code InvalidEmailVerificationTokenException} when the token
     * subject is not a valid UUID.
     *
     * @return a new {@code InvalidEmailVerificationTokenException} with {@link Reason#MALFORMED_SUBJECT}
     */
    public static InvalidEmailVerificationTokenException malformedSubject() {
        return new InvalidEmailVerificationTokenException(Reason.MALFORMED_SUBJECT, null);
    }

    /**
     * Creates a new {@code InvalidEmailVerificationTokenException} when the token
     * subject is not a valid UUID, preserving the underlying cause.
     *
     * @param cause the underlying exception; may be {@code null}
     * @return a new {@code InvalidEmailVerificationTokenException} with {@link Reason#MALFORMED_SUBJECT}
     */
    public static InvalidEmailVerificationTokenException malformedSubject(Throwable cause) {
        return new InvalidEmailVerificationTokenException(Reason.MALFORMED_SUBJECT, cause);
    }

    /**
     * Creates a new {@code InvalidEmailVerificationTokenException} with an explicit
     * reason and underlying cause.
     *
     * @param reason the specific failure reason; must not be {@code null}
     * @param cause  the underlying library exception; may be {@code null}
     */
    private InvalidEmailVerificationTokenException(@NonNull Reason reason, Throwable cause) {
        super(buildMessage(reason), HttpStatus.BAD_REQUEST, cause);
        this.reason = reason;
    }

    /**
     * Builds the detail message for a given failure reason.
     *
     * @param reason the failure reason
     * @return the formatted detail message
     */
    private static String buildMessage(Reason reason) {
        return switch (reason) {
            case INVALID_OR_EXPIRED -> "Invalid or expired email verification token.";
            case MALFORMED_SUBJECT -> "Invalid email ID format in verification token.";
        };
    }
}