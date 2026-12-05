package com.artelier.api.verification.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a user requests a new verification email before the
 * resend cooldown period has elapsed.
 *
 * <p>Maps to {@link HttpStatus#TOO_MANY_REQUESTS} (429), which is the
 * semantically correct status for rate-limited operations and allows clients
 * to implement an automatic retry based on the remaining wait time.</p>
 *
 * <h2>Retry-after semantics</h2>
 * <p>The remaining wait time is embedded in the message so that clients
 * without a structured {@code Retry-After} header can still surface a
 * meaningful message to the user (e.g. "Please wait 42 seconds..."). The raw
 * {@code retryAfterSeconds} value is also exposed via {@link #getRetryAfterSeconds()}
 * so the global exception handler can emit a standards-compliant
 * {@code Retry-After} header.</p>
 *
 * <p>This is a business-rule violation, not a transient failure: retrying
 * immediately will always fail, so the exception is not retryable in the
 * Kafka sense and is intended for the synchronous request path only.</p>
 *
 * @see ArtelierException
 */
@Getter
public class VerificationResendTooSoonException extends ArtelierException {

    /**
     * Remaining cooldown time in whole seconds (rounded up) before a new
     * verification email can be requested.
     */
    private final long retryAfterSeconds;

    /**
     * Creates a new {@code VerificationResendTooSoonException} indicating how
     * long the client must wait before requesting another verification email.
     *
     * @param retryAfterSeconds whole seconds remaining in the cooldown window,
     *                          rounded up; must be positive
     * @return a new {@code VerificationResendTooSoonException} with HTTP 429
     */
    public static VerificationResendTooSoonException retryAfterSeconds(long retryAfterSeconds) {
        return new VerificationResendTooSoonException(retryAfterSeconds);
    }

    /**
     * Constructs a new {@code VerificationResendTooSoonException} with a
     * message indicating how long the client must wait before retrying.
     *
     * @param retryAfterSeconds the number of seconds the client must wait
     *                          before requesting another verification email;
     *                          must be positive
     */
    private VerificationResendTooSoonException(long retryAfterSeconds) {
        super(
                "Please wait " + retryAfterSeconds + " seconds before requesting another verification email.",
                HttpStatus.TOO_MANY_REQUESTS,
                null
        );
        this.retryAfterSeconds = retryAfterSeconds;
    }
}