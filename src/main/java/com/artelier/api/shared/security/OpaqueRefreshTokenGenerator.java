package com.artelier.api.shared.security;

import com.artelier.api.shared.util.Hasher;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Utility generator class responsible for producing cryptographically secure,
 * URL-safe opaque refresh tokens.
 *
 * <p>Utilizes a cryptographically strong pseudo-random number generator ({@link SecureRandom})
 * and URL-safe Base64 encoding without padding.</p>
 *
 * <p>Tokens are opaque: they carry no structured data and are meaningless without
 * the server-side record that maps them to a session/user. The 256-bit entropy
 * (32 bytes) makes collision and guessing infeasible. URL-safe Base64 without
 * padding ensures the string can travel in HTTP headers, query strings, or JSON
 * bodies without escaping.</p>
 *
 * <p><strong>Statelessness.</strong> This generator does not store, track, or
 * invalidate tokens. Lifecycle (issuance, rotation, revocation) is the
 * responsibility of the auth service; this utility only produces the random
 * material. Two calls may, in principle, return the same string, but the
 * probability is negligible for any realistic usage.</p>
 */
public final class OpaqueRefreshTokenGenerator {

    /**
     * Cryptographically secure pseudo-random number generator instance for token generation.
     *
     * <p>Shared across calls; {@link SecureRandom} is thread-safe and intended to be
     * reused (re-seeding per call is wasteful and potentially harmful).</p>
     */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * Private constructor to prevent instantiation of this utility class.
     */
    private OpaqueRefreshTokenGenerator() {
    }

    /**
     * Generates a new cryptographically secure, URL-safe opaque refresh token string.
     *
     * <p>The token has 256 bits of entropy (32 random bytes), encoded as URL-safe
     * Base64 without padding. It is not guaranteed to be unique in a mathematical
     * sense, but the collision probability is negligible for any realistic usage.</p>
     *
     * <p>The caller is responsible for storing a hash of the returned value (see
     * {@link Hasher}) and for invalidating previously issued tokens according to
     * the auth service's rotation policy; this generator does neither.</p>
     *
     * @return a random 256-bit (32 bytes) encoded string suitable for use as a refresh token;
     *         never {@code null} and never blank
     */
    public static String generate() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }
}
