package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.jwt.InvalidJwtSecretException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;

import javax.crypto.SecretKey;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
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

    /**
     * Process-wide cache of derived HMAC keys, keyed by the raw secret string.
     *
     * <p>The map is small (one entry per configured secret) and never cleared at
     * runtime; if secret rotation is ever implemented, add an eviction path (or
     * key by a hash of the secret plus a rotation id). Values are
     * {@link SecretKey} instances, which are immutable and thread-safe.</p>
     */
    private static final ConcurrentHashMap<String, SecretKey> KEY_CACHE =
            new ConcurrentHashMap<>();

    /**
     * Constructs a new {@code JwtTokenBuilder} with a specified character set,
     * initializing the underlying cryptographic core.
     *
     * @param secret           the secret string used for signing
     * @param charset          the character set used to convert the secret into bytes
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the token issuer identifier
     * @throws IllegalArgumentException if the secret key contains fewer than 32 bytes
     */
    public JwtTokenBuilder(String secret, Charset charset, long expirationMillis, String issuer) {
        super(secret, charset, expirationMillis, issuer);
    }

    /**
     * Constructs a new {@code JwtTokenBuilder} using standard UTF-8 charset encoding.
     *
     * @param secret           the secret string used for signing
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the token issuer identifier
     * @throws IllegalArgumentException if the secret key contains fewer than 32 bytes
     */
    public JwtTokenBuilder(String secret, long expirationMillis, String issuer) {
        super(secret, expirationMillis, issuer);
    }

    /**
     * Generates a signed JWT compact string using the specified parameters, a
     * {@link TokenSpec} carrying the variable token data, and an optional key ID.
     *
     * <p>This is the canonical overload; the other one delegates to it. Claims set
     * on the token:</p>
     * <ul>
     *   <li>{@code iss} — the supplied issuer</li>
     *   <li>{@code sub} — {@link TokenSpec#subject()}</li>
     *   <li>{@code jti} — {@link TokenSpec#idToken()}, omitted when {@code null}</li>
     *   <li>{@code iat} — the current instant</li>
     *   <li>{@code exp} — {@code iat + expirationMillis}</li>
     *   <li>{@code reason} — {@link TokenSpec#reason()}, indicating the purpose
     *       for which the token was issued (e.g., access, refresh, email verification)</li>
     *   <li>{@code kid} — the supplied {@code keyId}, included in the header only
     *       when non-null and non-blank</li>
     *   <li>every entry of {@link TokenSpec#claims()}, when non-null and non-empty</li>
     * </ul>
     *
     * <p>The signing key is derived once per distinct {@code secret} value and
     * cached for the lifetime of the JVM; repeated calls with the same secret do
     * not pay the derivation cost.</p>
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
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMillis)))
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

    /**
     * Generates a signed JWT compact string using the specified parameters and a
     * {@link TokenSpec}, without a key identifier.
     *
     * <p>Convenience overload of
     * {@link #generateToken(String, long, String, String, TokenSpec)} with
     * {@code keyId} set to {@code null}.</p>
     *
     * @param secret           the secret string used to derive the signing key
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer
     * @param spec             the variable token data (subject, idToken, reason, claims);
     *                         must not be {@code null} and its {@code reason} must not be {@code null}
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code spec} or its {@code reason} is {@code null}
     */
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            TokenSpec spec
    ) {
        return generateToken(secret, expirationMillis, issuer, null, spec);
    }

    /**
     * Returns the cached HMAC {@link SecretKey} for the given raw secret, deriving
     * it on first use.
     *
     * <p>The derivation enforces the 32-byte minimum (256 bits) required by
     * {@link Keys#hmacShaKeyFor(byte[])}; a too-short secret results in
     * {@link WeakKeyException} (a subclass of {@link IllegalArgumentException}).</p>
     *
     * @param secret the raw secret string; must not be {@code null}
     * @return the derived {@link SecretKey}; never {@code null}
     * @throws IllegalArgumentException if the secret is shorter than 32 bytes
     * @throws InvalidJwtSecretException if the secret is shorter than the required minimum
     */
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