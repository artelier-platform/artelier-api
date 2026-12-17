package com.artelier.api.shared.security;

import com.artelier.api.shared.exception.jwt.InvalidJwtSecretException;
import io.jsonwebtoken.security.Keys;
import lombok.Getter;

import javax.crypto.SecretKey;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Abstract base class providing core cryptographic initialization, secret key generation,
 * and configuration properties for JWT utility components.
 *
 * <p>Handles secret validation, minimum key length requirements (at least 256 bits / 32 bytes),
 * and HMAC signing key derivation.</p>
 *
 * <p><strong>Construction contract.</strong> The protected constructors are the
 * <em>only</em> way to obtain a fully validated instance: they enforce the 32-byte
 * minimum and derive the {@link SecretKey}. Lombok's {@code @SuperBuilder} was
 * deliberately removed because its generated builder bypassed these constructors
 * and therefore skipped the length validation. If a builder is needed in the
 * future, it must delegate to one of these constructors.</p>
 *
 * <p><strong>Failure mode.</strong> A secret shorter than 32 bytes results in
 * {@link InvalidJwtSecretException} (an {@link com.artelier.api.shared.exception.ArtelierException}
 * mapped to HTTP 500), never in a raw {@link IllegalArgumentException}. This
 * distinguishes "server misconfiguration" from "bad client input" and lets the
 * global exception handler treat it uniformly with other domain exceptions.</p>
 *
 * <p><strong>Immutability.</strong> All fields are {@code final}; instances are safe
 * to share across threads. The {@link SecretKey} is derived once at construction and
 * reused for signing/verification.</p>
 *
 * @see JwtTokenBuilder
 * @see JwtTokenParser
 * @see InvalidJwtSecretException
 */
public abstract class JwtCore {

    /**
     * The raw secret string used for HMAC signing and validation.
     *
     * <p>Kept for reference/debugging only; the actual signing and verification
     * use {@link #secretKey}. Never log this value.</p>
     */
    protected final String secret;

    /**
     * The token expiration time in milliseconds.
     *
     * <p>Used as the {@code exp} claim on issued tokens and as the reference window
     * on verification. Exposed via Lombok's {@link Getter} for callers that need to
     * align other TTLs (e.g. refresh-token lifetime) with the access-token lifetime.</p>
     */
    @Getter
    protected final long expirationMillis;

    /**
     * The expected issuer identifier for generated and parsed tokens.
     *
     * <p>Embedded as the {@code iss} claim on issued tokens and enforced on
     * verification via {@code requireIssuer(issuer)} in the parser.</p>
     */
    protected final String issuer;

    /**
     * The cryptographic secret key derived from the secret string.
     *
     * <p>Produced by {@link Keys#hmacShaKeyFor(byte[])} from the secret bytes; it is
     * the key actually used for HMAC signing and verification. Derived once at
     * construction and never mutated.</p>
     */
    protected final SecretKey secretKey;

    /**
     * Constructs a new {@code JwtCore} instance with a specified character set,
     * validating the key length and initializing the cryptographic signing key.
     *
     * @param secret           the secret string used for signing; must produce at
     *                         least 32 bytes when encoded with {@code charset}
     * @param charset          the character set used to convert the secret into bytes
     *                         (defaults to UTF-8 if {@code null})
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the token issuer identifier
     * @throws InvalidJwtSecretException if the secret key contains fewer than 32 bytes
     */
    protected JwtCore(String secret, Charset charset, long expirationMillis, String issuer) {
        this.secret = secret;
        this.expirationMillis = expirationMillis;
        this.issuer = issuer;

        Charset effectiveCharset = (charset != null) ? charset : StandardCharsets.UTF_8;

        byte[] keyBytes = secret.getBytes(effectiveCharset);
        if (keyBytes.length < InvalidJwtSecretException.MIN_SECRET_BYTES) {
            throw InvalidJwtSecretException.tooShort(keyBytes.length);
        }
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * Constructs a new {@code JwtCore} instance using standard UTF-8 charset encoding.
     *
     * @param secret           the secret string used for signing
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the token issuer identifier
     * @throws InvalidJwtSecretException if the secret key contains fewer than 32 bytes
     */
    protected JwtCore(String secret, long expirationMillis, String issuer) {
        this(secret, StandardCharsets.UTF_8, expirationMillis, issuer);
    }
}
