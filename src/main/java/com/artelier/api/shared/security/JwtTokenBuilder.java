package com.artelier.api.shared.security;

import com.artelier.api.shared.exception.jwt.InvalidJwtSecretException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

/**
 * Utility builder class extending {@link JwtCore} to construct and sign JSON Web Tokens (JWT)
 * with custom claims, expiration times, key identifiers, and subjects.
 *
 * <p>All token-generation methods are {@code static}: this class is used as a
 * utility namespace, not as an instance. The inheritance from {@link JwtCore} is
 * used to reuse the secret-key derivation and validation, but no instance state
 * of {@code JwtTokenBuilder} is ever used.</p>
 *
 * <p><strong>Key derivation caching.</strong> The static {@code generateToken}
 * overloads derive the HMAC {@link SecretKey} from the raw secret once per
 * distinct secret value and cache it in a process-wide
 * {@link ConcurrentHashMap}. This avoids re-running
 * {@link Keys#hmacShaKeyFor(byte[])} (and its length validation) on every token
 * emitted, which matters in high-throughput auth paths. The cache is keyed by the
 * secret string itself; secrets are short and few (typically one per
 * environment), so the map stays tiny. Secrets are not logged and the map is
 * never exposed.</p>
 *
 * <p><strong>Optional fields.</strong> {@code keyId} is included in the JWT header
 * only when non-null and non-blank; {@link TokenSpec#idToken()} and
 * {@link TokenSpec#claims()} are omitted when {@code null}. This lets the same
 * builder serve both access tokens (which typically set {@code idToken} to the
 * session id) and simple verification tokens (which only need a subject).</p>
 *
 * @see JwtCore
 * @see JwtTokenParser
 * @see TokenSpec
 */
public class JwtTokenBuilder extends JwtCore {

    private static final ConcurrentHashMap<String, SecretKey> KEY_CACHE =
            new ConcurrentHashMap<>();

    public JwtTokenBuilder(String secret, Charset charset, long expirationMillis, String issuer) {
        super(secret, charset, expirationMillis, issuer);
    }

    public JwtTokenBuilder(String secret, long expirationMillis, String issuer) {
        super(secret, expirationMillis, issuer);
    }

    /**
     * Generates a signed JWT compact string using the specified parameters, a
     * {@link TokenSpec} carrying the variable token data, and an optional key ID.
     *
     * <p>JJWT's builder API requires {@link java.util.Date} for {@code iat} and
     * {@code exp}; this method converts from {@link Instant} at the boundary so
     * the rest of the codebase can stay on {@code java.time}.</p>
     *
     * @param secret           the secret string used to derive the signing key
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer
     * @param keyId            the optional key identifier to include in the JWT header
     *                         (can be {@code null} or blank)
     * @param spec             the variable token data (subject, idToken, reason, claims);
     *                         must not be {@code null} and its {@code reason} must not be {@code null}
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code spec} or its {@code reason} is {@code null}
     */
    @SuppressWarnings("java:S2143") // JJWT 0.12 API requires java.util.Date for iat/exp
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            String keyId,
            TokenSpec spec
    ) {
        requireNonNull(spec, "spec");

        SecretKey signingKey = signingKeyFor(secret);

        Instant now = Instant.now();

        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(spec.subject())
                .id(spec.idToken())
                .issuedAt(java.util.Date.from(now))
                .expiration(java.util.Date.from(now.plusMillis(expirationMillis)))
                .claim("reason", spec.reason().name())
                .signWith(signingKey);

        if (keyId != null && !keyId.isBlank()) {
            builder.header().keyId(keyId);
        }

        Map<String, Object> claims = spec.claims();
        if (claims != null && !claims.isEmpty()) {
            builder.claims(claims);
        }

        return builder.compact();
    }

    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            TokenSpec spec
    ) {
        return generateToken(secret, expirationMillis, issuer, null, spec);
    }

    private static SecretKey signingKeyFor(String secret) {
        return KEY_CACHE.computeIfAbsent(secret, s -> {
            byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < InvalidJwtSecretException.MIN_SECRET_BYTES) {
                throw InvalidJwtSecretException.tooShort(bytes.length);
            }
            return Keys.hmacShaKeyFor(bytes);
        });
    }
}