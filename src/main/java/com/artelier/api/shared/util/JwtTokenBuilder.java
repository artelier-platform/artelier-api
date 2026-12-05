package com.artelier.api.shared.util;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.exception.jwt.InvalidJwtSecretException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.SecretKey;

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
 * only when non-null and non-blank; {@code idToken} and {@code claims} are omitted
 * when {@code null}. This lets the same builder serve both access tokens (which
 * typically set {@code idToken} to the session id) and simple verification tokens
 * (which only need a subject).</p>
 *
 * @see JwtCore
 * @see JwtTokenParser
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
     * Generates a signed JWT compact string using the specified parameters, claims, and optional key ID.
     *
     * <p>Claims set on the token:</p>
     * <ul>
     *   <li>{@code iss} — the supplied issuer</li>
     *   <li>{@code sub} — the supplied subject (typically the user or email id)</li>
     *   <li>{@code jti} — the supplied {@code idToken}, omitted when {@code null}</li>
     *   <li>{@code iat} — the current instant</li>
     *   <li>{@code exp} — {@code iat + expirationMillis}</li>
     *   <li>{@code reason} — the supplied {@link TokenReason}, indicating the purpose
     *       for which the token was issued (e.g., access, refresh, email verification)</li>
     *   <li>{@code kid} — the supplied {@code keyId}, included in the header only
     *       when non-null and non-blank</li>
     *   <li>every entry of {@code claims}, when non-null and non-empty</li>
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
     * @param subject          the subject (typically the user ID) of the token
     * @param idToken          the unique identifier (typically the session ID) of the token
     * @param reason           the reason for which the token is issued
     *                         (e.g., {@link TokenReason#ACCESS}, {@link TokenReason#REFRESH},
     *                         {@link TokenReason#EMAIL_VERIFICATION}); must not be {@code null}
     * @param claims           a map of custom claims to include in the token payload
     *                         (can be {@code null} or empty)
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code reason} is {@code null}
     */
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            String keyId,
            String subject,
            String idToken,
            TokenReason reason,
            Map<String, Object> claims
    ) {
        Objects.requireNonNull(reason, "reason must not be null");

        SecretKey signingKey = signingKeyFor(secret);

        Instant now = Instant.now();

        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(subject)
                .id(idToken)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMillis)))
                .claim("reason", reason.name())
                .signWith(signingKey);

        if (keyId != null && !keyId.isBlank()) {
            builder.header().keyId(keyId);
        }

        if (claims != null && !claims.isEmpty()) {
            builder.claims(claims);
        }

        return builder.compact();
    }

    /**
     * Generates a signed JWT compact string using the specified parameters, key identifier, subject,
     * session token identifier, and token reason, without additional custom claims.
     *
     * <p>This is a convenience overload of
     * {@link #generateToken(String, long, String, String, String, String, TokenReason, Map)}
     * with no custom claims.</p>
     *
     * @param secret           the secret string used to derive the signing key
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer
     * @param keyId            the optional key identifier to include in the JWT header
     *                         (can be {@code null} or blank)
     * @param subject          the subject of the token
     * @param idToken          the unique session token identifier
     * @param reason           the reason for which the token is issued
     *                         (e.g., {@link TokenReason#ACCESS}, {@link TokenReason#REFRESH},
     *                         {@link TokenReason#EMAIL_VERIFICATION}); must not be {@code null}
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code reason} is {@code null}
     */
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            String keyId,
            String subject,
            String idToken,
            TokenReason reason
    ) {
        return generateToken(secret, expirationMillis, issuer, keyId, subject, idToken, reason, null);
    }

    /**
     * Generates a signed JWT compact string using the specified parameters, key identifier, and subject,
     * without token identifiers or custom claims.
     *
     * <p>This is a convenience overload of
     * {@link #generateToken(String, long, String, String, String, String, TokenReason)}
     * that omits the token identifier ({@code idToken} defaults to {@code null}).</p>
     *
     * @param secret           the secret string used to derive the signing key
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer
     * @param keyId            the optional key identifier to include in the JWT header
     *                         (can be {@code null} or blank)
     * @param subject          the subject of the token
     * @param reason           the reason for which the token is issued
     *                         (e.g., {@link TokenReason#ACCESS}, {@link TokenReason#REFRESH},
     *                         {@link TokenReason#EMAIL_VERIFICATION}); must not be {@code null}
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code reason} is {@code null}
     */
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            String keyId,
            String subject,
            TokenReason reason
    ) {
        return generateToken(secret, expirationMillis, issuer, keyId, subject, null, reason, null);
    }

    /**
     * Generates a basic signed JWT compact string using only the secret, expiration, issuer,
     * subject, and token reason.
     *
     * <p>This is a convenience overload of
     * {@link #generateToken(String, long, String, String, String, String, TokenReason, Map)}
     * that omits the key identifier, the token identifier, and custom claims
     * ({@code keyId} and {@code idToken} default to {@code null}).</p>
     *
     * @param secret           the secret string used to derive the signing key
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer
     * @param subject          the subject of the token
     * @param reason           the reason for which the token is issued
     *                         (e.g., {@link TokenReason#ACCESS}, {@link TokenReason#REFRESH},
     *                         {@link TokenReason#EMAIL_VERIFICATION}); must not be {@code null}
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code reason} is {@code null}
     */
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            String subject,
            TokenReason reason
    ) {
        return generateToken(secret, expirationMillis, issuer, null, subject, null, reason, null);
    }

    /**
     * Generates a signed JWT compact string using the specified parameters, subject, token reason,
     * and custom claims, without a key identifier or token identifier.
     *
     * <p>This is a convenience overload of
     * {@link #generateToken(String, long, String, String, String, String, TokenReason, Map)}
     * that omits the key identifier and the token identifier
     * ({@code keyId} and {@code idToken} default to {@code null}).</p>
     *
     * @param secret           the secret string used to derive the signing key
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer
     * @param subject          the subject of the token
     * @param reason           the reason for which the token is issued
     *                         (e.g., {@link TokenReason#ACCESS}, {@link TokenReason#REFRESH},
     *                         {@link TokenReason#EMAIL_VERIFICATION}); must not be {@code null}
     * @param claims           a map of custom claims to include in the token payload
     *                         (can be {@code null} or empty)
     * @return the compact signed JWT string
     * @throws IllegalArgumentException if the derived secret key is shorter than 32 bytes
     * @throws NullPointerException     if {@code reason} is {@code null}
     */
    public static String generateToken(
            String secret,
            long expirationMillis,
            String issuer,
            String subject,
            TokenReason reason,
            Map<String, Object> claims
    ) {
        return generateToken(secret, expirationMillis, issuer, null, subject, null, reason, claims);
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