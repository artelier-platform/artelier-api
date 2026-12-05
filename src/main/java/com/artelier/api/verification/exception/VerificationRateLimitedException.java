package com.artelier.api.verification.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.util.UUID;

/**
 * Exception thrown when a verification email is requested too frequently
 * for the same email address. Extends {@link ArtelierException} to integrate
 * with centralized global exception handling and standardized error responses.
 *
 * <p>Carries {@code emailId} and {@code retryAfter} so the global handler can
 * expose retry timing (such as via a {@code Retry-After} header).</p>
 */
@Getter
public class VerificationRateLimitedException extends ArtelierException {

    /**
     * Identifier of the email record that hit the verification resend rate limit.
     */
    private final UUID emailId;

    /**
     * Minimum wait duration before another verification email may be requested.
     */
    private final Duration retryAfter;

    /**
     * Creates a new {@code VerificationRateLimitedException} with HTTP status
     * {@link HttpStatus#TOO_MANY_REQUESTS}.
     *
     * @param emailId    identifier of the rate-limited email record
     * @param retryAfter duration to wait before retrying
     */
    public VerificationRateLimitedException(UUID emailId, Duration retryAfter) {
        super(
                "Verification email requested too recently for email " + emailId,
                HttpStatus.TOO_MANY_REQUESTS
        );
        this.emailId = emailId;
        this.retryAfter = retryAfter;
    }

    /**
     * Creates a new {@code VerificationRateLimitedException} with the given email ID
     * and retry duration.
     *
     * @param emailId    identifier of the rate-limited email record
     * @param retryAfter duration to wait before retrying
     * @return new {@code VerificationRateLimitedException} instance
     */
    public static VerificationRateLimitedException of(UUID emailId, Duration retryAfter) {
        return new VerificationRateLimitedException(emailId, retryAfter);
    }
}