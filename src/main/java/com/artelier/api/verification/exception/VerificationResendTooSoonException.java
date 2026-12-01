package com.artelier.api.verification.exception;

import com.artelier.api.shared.exception.ArtelierException;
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
 * meaningful message to the user (e.g. "Please wait 42 seconds..."). If the
 * global exception handler ever needs to emit a standards-compliant
 * {@code Retry-After} header, it will need access to the raw
 * {@code retryAfterSeconds} value; consider exposing it as a field if that
 * becomes necessary.</p>
 *
 * <p>This is a business-rule violation, not a transient failure: retrying
 * immediately will always fail, so the exception is not retryable in the
 * Kafka sense and is intended for the synchronous request path only.</p>
 */
public class VerificationResendTooSoonException extends ArtelierException {

    /**
     * Constructs a new {@code VerificationResendTooSoonException} with a
     * message indicating how long the client must wait before retrying.
     *
     * <p>The constructed message is of the form
     * {@code "Please wait <N> seconds before requesting another verification email."}.
     * The value is expected to be the number of whole seconds remaining in
     * the cooldown, rounded up, so that the client never sees a value that
     * would allow it to retry too early.</p>
     *
     * @param retryAfterSeconds the number of seconds the client must wait
     *                          before requesting another verification email;
     *                          must be positive
     */
    public VerificationResendTooSoonException(long retryAfterSeconds) {
        super("Please wait " + retryAfterSeconds
                        + " seconds before requesting another verification email.",
                HttpStatus.TOO_MANY_REQUESTS,
                (Throwable) null);
    }
}