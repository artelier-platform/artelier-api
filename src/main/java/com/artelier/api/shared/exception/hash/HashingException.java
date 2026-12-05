package com.artelier.api.shared.exception.hash;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a cryptographic hash cannot be produced.
 *
 * <p>Maps to {@link HttpStatus#INTERNAL_SERVER_ERROR} (HTTP 500): a hashing
 * failure is a <strong>server-side infrastructure problem</strong>, not a client
 * error. The only realistic cause is that the configured JCA algorithm is not
 * available in the running JVM — a deployment or configuration mistake that the
 * client cannot fix.</p>
 *
 * <p>Typical source: {@link com.artelier.api.shared.util.Hasher#hash(String, String, java.nio.charset.Charset)}
 * when {@link java.security.MessageDigest#getInstance(String)} throws
 * {@link java.security.NoSuchAlgorithmException}. The original exception is
 * preserved as the cause so the stack trace points to the exact algorithm name.</p>
 *
 * <p><strong>Message is built here, not by callers.</strong> The exception takes
 * the algorithm name as a parameter and formats the detail message internally.
 * This guarantees a consistent, informative message across call sites and avoids
 * leaking the input data or the resulting digest into logs.</p>
 *
 * <p><strong>No sensitive data is exposed.</strong> The message contains only the
 * algorithm name (safe to log), never the input data or the hash.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.shared.util.Hasher
 */
@Getter
public class HashingException extends ArtelierException {

    /**
     * The name of the hashing algorithm that was requested and could not be
     * resolved by the JCA provider.
     *
     * <p>Exposed for diagnostics and testing. Never contains user data.</p>
     */
    private final String algorithm;

    /**
     * Creates a {@code HashingException} for an unavailable hashing algorithm.
     *
     * @param algorithm the JCA algorithm name that could not be resolved (e.g.
     *                  {@code "SHA-256"}); must not be {@code null}
     * @return a new {@code HashingException} with HTTP 500
     */
    public static HashingException unavailableAlgorithm(String algorithm) {
        return new HashingException(algorithm, null);
    }

    /**
     * Creates a {@code HashingException} for an unavailable hashing algorithm,
     * chaining an underlying cause.
     *
     * @param algorithm the JCA algorithm name that could not be resolved (e.g.
     *                  {@code "SHA-256"}); must not be {@code null}
     * @param cause     the underlying exception (e.g.
     *                  {@link java.security.NoSuchAlgorithmException}); may be
     *                  {@code null}
     * @return a new {@code HashingException} with HTTP 500
     */
    public static HashingException unavailableAlgorithm(String algorithm, Throwable cause) {
        return new HashingException(algorithm, cause);
    }

    /**
     * Creates a new {@code HashingException} for a hashing algorithm that is not
     * available in the running JVM.
     *
     * <p>The generated message follows the pattern
     * {@code "Hashing algorithm not available: <algorithm>"}.</p>
     *
     * @param algorithm the JCA algorithm name that could not be resolved (e.g.
     *                  {@code "SHA-256"}); must not be {@code null}
     * @param cause     the underlying exception (e.g.
     *                  {@link java.security.NoSuchAlgorithmException}); may be
     *                  {@code null}
     */
    private HashingException(String algorithm, Throwable cause) {
        super(
                "Hashing algorithm not available: " + algorithm,
                HttpStatus.INTERNAL_SERVER_ERROR,
                cause
        );
        this.algorithm = algorithm;
    }
}