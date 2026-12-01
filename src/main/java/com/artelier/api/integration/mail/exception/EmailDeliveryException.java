package com.artelier.api.integration.mail.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a transactional email cannot be delivered through the
 * underlying mail provider (e.g., Brevo).
 *
 * <p>Extends {@link ArtelierException} so that it is handled by the centralized
 * global exception handler and translated into a standardized error response.
 * The associated HTTP status is {@link HttpStatus#BAD_GATEWAY} (502), which
 * reflects that the failure originates in an upstream dependency (the mail
 * provider) rather than in the application itself; this keeps client-facing
 * error semantics accurate when the exception surfaces from a synchronous
 * call path (e.g. an admin-triggered resend endpoint).</p>
 *
 * <h2>Retry semantics</h2>
 * <p>Instances of this exception are considered <b>retryable</b> by the Kafka
 * error handler (see {@code KafkaConfig#kafkaErrorHandler}): the underlying
 * cause is typically a transient network failure, a provider 5xx, or a
 * timeout. After the configured retry budget is exhausted, the record is
 * forwarded to the {@code email-verification.DLT} dead-letter topic.</p>
 *
 * <p>If a failure is known to be permanent (e.g. the provider rejects the
 * recipient address with a 4xx), a more specific, non-retryable subclass
 * should be thrown instead so that the retry budget is not wasted.</p>
 */
public class EmailDeliveryException extends ArtelierException {

    private static final String DEFAULT_MESSAGE = "The email could not be sent";

    /**
     * Constructs a new {@code EmailDeliveryException} with a default,
     * user-facing message and the given underlying cause.
     *
     * <p>Prefer this constructor when the cause already carries enough
     * diagnostic detail (e.g. a {@code FeignException} with status and body)
     * and the message is meant to be surfaced to end users as-is.</p>
     *
     * @param cause the underlying exception that triggered this error; must
     *              not be {@code null}, as it is the primary source of
     *              diagnostic information for this exception
     */
    public EmailDeliveryException(Throwable cause) {
        super(DEFAULT_MESSAGE, HttpStatus.BAD_GATEWAY, cause);
    }

    /**
     * Constructs a new {@code EmailDeliveryException} with the specified
     * detail message and underlying cause.
     *
     * <p>Use this constructor when the call site can provide context that the
     * cause alone does not convey (e.g. the kind of email being sent, the
     * recipient, or the operation that triggered the send). The message is
     * intended for logs and diagnostics; it should not leak secrets or
     * internal identifiers beyond what the global handler is willing to
     * expose.</p>
     *
     * @param message the detail message explaining the reason for the
     *                exception; should be concise and safe to log
     * @param cause   the underlying exception that triggered this error; must
     *                not be {@code null}
     */
    public EmailDeliveryException(String message, Throwable cause) {
        super(message, HttpStatus.BAD_GATEWAY, cause);
    }
}