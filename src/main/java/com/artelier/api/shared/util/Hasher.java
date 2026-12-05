package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.hash.HashingException;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Utility class that provides generic hashing functionality.
 * Uses MessageDigest to generate cryptographic hashes and HexFormat
 * to represent the resulting bytes as hexadecimal strings.
 *
 * <p><strong>Not for passwords.</strong> This utility produces a fast, single-round
 * hash suitable for integrity checks and opaque identifiers (e.g. refresh-token
 * lookup keys). It is <em>not</em> a password-hashing function: for credentials,
 * use a dedicated, deliberately slow KDF (BCrypt, Argon2, SCrypt) via a proper
 * password encoder.</p>
 *
 * <p>The class is stateless and thread-safe; {@link MessageDigest} is obtained per
 * call, so there is no shared mutable state.</p>
 */
public class Hasher {

    private Hasher() {
        /* This utility class should not be instantiated */
    }

    /**
     * Generates a hash from the provided data using the specified algorithm
     * and character encoding.
     *
     * <p>The result is the lower-case hexadecimal representation of the digest
     * bytes (e.g. 64 hex chars for SHA-256). The input is encoded with the given
     * {@code charset} before hashing, so the same string with different charsets
     * produces different hashes — callers must agree on the charset.</p>
     *
     * @param algorithm the hashing algorithm to use (e.g. {@code SHA-256});
     *                  must be a JCA algorithm name; must not be {@code null}
     * @param data      the input data to be hashed; must not be {@code null}
     * @param charset   the character encoding used to convert the input data into
     *                  bytes; must not be {@code null}
     * @return the hexadecimal representation of the generated hash; never {@code null}
     * @throws IllegalArgumentException if {@code algorithm}, {@code data} or
     *                                  {@code charset} is {@code null}
     * @throws HashingException         if the specified hashing algorithm is unavailable
     */
    public static String hash(
            String algorithm,
            String data,
            Charset charset
    ) {
        if (algorithm == null) {
            throw new IllegalArgumentException("Hashing algorithm cannot be null");
        }
        if (data == null) {
            throw new IllegalArgumentException("Input data cannot be null");
        }
        if (charset == null) {
            throw new IllegalArgumentException("Charset cannot be null");
        }

        try {
            MessageDigest md = MessageDigest.getInstance(algorithm);

            byte[] hashedBytes = md.digest(
                    data.getBytes(charset)
            );

            HexFormat hex = HexFormat.of();

            return hex.formatHex(hashedBytes);

        } catch (NoSuchAlgorithmException e) {
            throw HashingException.unavailableAlgorithm(algorithm, e);
        }
    }
}