package com.artelier.api.shared.exception.jwt;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when the configured JWT secret does not meet the minimum
 * cryptographic requirements for HMAC signing.
 *
 * <p>Maps to {@link HttpStatus#INTERNAL_SERVER_ERROR} (HTTP 500): a secret that is
 * too short is a <strong>server misconfiguration</strong>, not a client error.
 * The correct fix is to rotate the secret in the deployment configuration; the
 * client cannot do anything about it.</p>
 *
 * <p>This exception is typically thrown during application startup, while
 * constructing the {@code JwtTokenParser} / {@code JwtTokenBuilder} beans from
 * {@code JwtProperties}. In that case it prevents the Spring context from
 * starting, which is the desired fail-fast behavior: a server with a weak JWT
 * secret must not accept traffic.</p>
 *
 * <p><strong>No secret material is exposed.</strong> The exception message reports
 * the <em>actual</em> byte length and the minimum required, but never the secret
 * itself. This lets operators diagnose the problem from the logs without leaking
 * credentials.</p>
 *
 * <p>The underlying {@code WeakKeyException} (or any other library exception)
 * is preserved as the cause when available, so the stack trace still points to
 * the exact origin.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.shared.util.JwtCore
 */
@Getter
public class InvalidJwtSecretException extends ArtelierException {

    /**
     * Minimum number of bytes required for an HMAC-SHA key, per RFC 7518 §3.2
     * (256 bits = 32 bytes for HS256).
     */
    public static final int MIN_SECRET_BYTES = 32;

    /**
     * The actual length, in bytes, of the rejected secret.
     *
     * <p>Exposed for diagnostics and testing. Never contains the secret itself.</p>
     */
    private final int actualLengthBytes;

    /**
     * Creates an {@code InvalidJwtSecretException} for a secret that is shorter
     * than {@value #MIN_SECRET_BYTES} bytes, without an underlying cause.
     *
     * @param actualLengthBytes the actual length of the secret in bytes; must be
     *                          non-negative
     * @return a new {@code InvalidJwtSecretException} with HTTP 500
     */
    public static InvalidJwtSecretException tooShort(int actualLengthBytes) {
        return new InvalidJwtSecretException(actualLengthBytes, null);
    }

    /**
     * Creates an {@code InvalidJwtSecretException} for a secret that is shorter
     * than {@value #MIN_SECRET_BYTES} bytes, preserving the underlying library
     * exception as the cause.
     *
     * @param actualLengthBytes the actual length of the secret in bytes; must be
     *                          non-negative
     * @param cause             the underlying exception (e.g.
     *                          {@code WeakKeyException}); may be {@code null}
     * @return a new {@code InvalidJwtSecretException} with HTTP 500
     */
    public static InvalidJwtSecretException tooShort(int actualLengthBytes, Throwable cause) {
        return new InvalidJwtSecretException(actualLengthBytes, cause);
    }

    /**
     * Creates a new {@code InvalidJwtSecretException} for a secret that is too
     * short, preserving the underlying library exception as the cause.
     *
     * <p>The generated message follows the pattern
     * {@code "JWT secret is too short: N bytes provided, at least 32 required."}.</p>
     *
     * @param actualLengthBytes the actual length of the secret in bytes; must be
     *                          non-negative
     * @param cause             the underlying exception (e.g.
     *                          {@code WeakKeyException}); may be {@code null}
     */
    private InvalidJwtSecretException(int actualLengthBytes, Throwable cause) {
        super(
                buildMessage(actualLengthBytes),
                HttpStatus.INTERNAL_SERVER_ERROR,
                cause
        );
        this.actualLengthBytes = actualLengthBytes;
    }

    /**
     * Builds the detail message for a given secret length.
     *
     * @param actualLengthBytes the actual length of the secret in bytes
     * @return the formatted detail message
     */
    private static String buildMessage(int actualLengthBytes) {
        return "JWT secret is too short: %d bytes provided, at least %d required."
                .formatted(actualLengthBytes, MIN_SECRET_BYTES);
    }
}