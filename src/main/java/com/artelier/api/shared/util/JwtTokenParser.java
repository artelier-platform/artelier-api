package com.artelier.api.shared.util;

import io.jsonwebtoken.*;

import java.nio.charset.Charset;
import java.util.Date;
import java.util.UUID;

/**
 * Utility parser class extending {@link JwtCore} to validate JSON Web Tokens (JWT),
 * verify signatures and issuers, and extract specific claims or standard token payloads
 * with type-safe conversion support.
 *
 * <p>The parser is configured on demand (via {@link #getParser()}) with the derived
 * {@link SecretKey} and the expected issuer. Every extraction method re-parses the
 * token: there is no in-memory cache, so the cost is one signature verification per
 * call. Callers that need several claims should obtain {@link Claims} once via
 * {@link #extractAllClaims(String)} and read from it.</p>
 *
 * <p><strong>Error model.</strong> Methods that parse the token throw
 * {@link JwtException} on failure (signature, structure, expiry, or wrong issuer).
 * Two validation entry points are provided:</p>
 * <ul>
 *   <li>{@link #validateToken(String)} returns a {@code boolean} and swallows all
 *       failures. Useful as a cheap pre-check, but loses the reason.</li>
 *   <li>{@link #validateTokenOrThrow(String)} returns normally on success and
 *       rethrows the original {@link JwtException} on failure. Preferred when the
 *       caller needs to distinguish "expired" from "tampered" from "malformed".</li>
 * </ul>
 *
 * @see JwtCore
 * @see JwtTokenBuilder
 */
public class JwtTokenParser extends JwtCore {

    /**
     * Constructs a new {@code JwtTokenParser} with a specified character set,
     * initializing the underlying cryptographic core.
     *
     * @param secret           the secret string used for verifying token signatures
     * @param charset          the character set used to convert the secret into bytes
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer identifier
     * @throws IllegalArgumentException if the secret key contains fewer than 32 bytes
     */
    public JwtTokenParser(String secret, Charset charset, long expirationMillis, String issuer) {
        super(secret, charset, expirationMillis, issuer);
    }

    /**
     * Constructs a new {@code JwtTokenParser} using standard UTF-8 charset encoding.
     *
     * @param secret           the secret string used for verifying token signatures
     * @param expirationMillis the token expiration time in milliseconds
     * @param issuer           the expected token issuer identifier
     * @throws IllegalArgumentException if the secret key contains fewer than 32 bytes
     */
    public JwtTokenParser(String secret, long expirationMillis, String issuer) {
        super(secret, expirationMillis, issuer);
    }

    /**
     * Validates the JWT signature, issuer, and expiration date.
     *
     * <p>This is a best-effort pre-check: it returns {@code false} for any failure
     * (expired, tampered, malformed, or wrong issuer) without distinguishing between
     * them. If the caller needs to know <em>why</em> validation failed, use
     * {@link #validateTokenOrThrow(String)} instead.</p>
     *
     * <p>The method does not mutate parser state; it is safe to call concurrently.</p>
     *
     * @param token the JWT access token string to validate; may be {@code null}
     * @return {@code true} if the token is successfully parsed and valid; {@code false} otherwise
     */
    public boolean validateToken(String token) {
        try {
            getParser().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Validates the JWT signature, issuer, and expiration date, rethrowing the
     * original failure.
     *
     * <p>Unlike {@link #validateToken(String)}, this method preserves the cause so
     * the caller can map specific failures to specific HTTP responses or domain
     * exceptions. Typical exception subtypes include
     * {@link ExpiredJwtException}, {@link SignatureException},
     * {@link MalformedJwtException}, and {@link IncorrectClaimException}.</p>
     *
     * @param token the JWT access token string to validate
     * @throws JwtException             if the token is invalid, expired, malformed,
     *                                  or has an unexpected issuer
     * @throws IllegalArgumentException if the token is {@code null} or blank
     */
    public void validateTokenOrThrow(String token) {
        getParser().parseSignedClaims(token);
    }

    /**
     * Extracts a specific claim value by its key name from the token payload.
     *
     * <p>Returns {@code null} if the claim is not present; callers must handle that
     * case explicitly.</p>
     *
     * @param token the JWT access token
     * @param claim the name of the claim to extract
     * @return the object value associated with the specified claim, or {@code null}
     *         if the claim is absent
     * @throws IllegalArgumentException if the claim name is {@code null} or empty
     * @throws JwtException             if the token is invalid, expired, or cannot be parsed
     */
    public Object extractClaim(String token, String claim) {
        if (claim == null || claim.isEmpty()) {
            throw new IllegalArgumentException("Claim cannot be null or empty");
        }
        return extractAllClaims(token).get(claim);
    }

    /**
     * Extracts a specific claim value by its key name and casts it to the requested type.
     *
     * <p>This is a convenience wrapper around {@link Claims#get(String, Class)}; the
     * conversion follows JJWT's type-coercion rules and throws if the value cannot be
     * converted to {@code requiredType}.</p>
     *
     * @param token        the JWT access token
     * @param claim        the name of the claim to extract
     * @param requiredType the target class type to cast the claim value into
     * @param <T>          the type parameter
     * @return the converted claim value of the specified type
     * @throws IllegalArgumentException if the claim name is {@code null} or empty
     * @throws JwtException             if the token is invalid or casting fails
     */
    public <T> T extractClaim(String token, String claim, Class<T> requiredType) {
        if (claim == null || claim.isEmpty()) {
            throw new IllegalArgumentException("Claim cannot be null or empty");
        }
        return extractAllClaims(token).get(claim, requiredType);
    }

    /**
     * Extracts the subject claim (typically the user ID) from the JWT token.
     *
     * @param token the JWT access token
     * @return the subject string, or {@code null} if the token has no subject
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public String extractSubject(String token) {
        return extractAllClaims(token).getSubject();
    }

    /**
     * Extracts the subject claim and parses it directly into a {@link UUID}.
     *
     * <p>The conversion is strict: a missing, empty, or non-UUID subject results in
     * a {@link JwtException}. The thrown exception preserves the original
     * {@link IllegalArgumentException} as its cause when the format is wrong, so the
     * caller can distinguish "missing subject" from "malformed subject" if needed.</p>
     *
     * @param token the JWT access token
     * @return the subject parsed as a {@link UUID}; never {@code null}
     * @throws JwtException if the subject is missing, empty, or not a valid UUID format
     */
    public UUID extractSubjectAsUuid(String token) {
        String subject = extractSubject(token);
        if (subject == null || subject.isEmpty()) {
            throw new JwtException("Token does not contain a valid subject.");
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            throw new JwtException("Invalid UUID format in token subject: %s".formatted(subject), e);
        }
    }

    /**
     * Extracts the unique token identifier claim (typically the session ID) from the JWT token.
     *
     * @param token the JWT access token
     * @return the token identifier string, or {@code null} if the token has no {@code jti}
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public String extractId(String token) {
        return extractAllClaims(token).getId();
    }

    /**
     * Extracts the unique token identifier claim and parses it directly into a {@link UUID}.
     *
     * @param token the JWT access token
     * @return the token ID parsed as a {@link UUID}; never {@code null}
     * @throws JwtException if the ID claim is missing, empty, or not a valid UUID format
     */
    public UUID extractIdAsUuid(String token) {
        String id = extractId(token);
        if (id == null || id.isEmpty()) {
            throw new JwtException("Token does not contain a valid ID claim.");
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new JwtException("Invalid UUID format in token ID claim: %s".formatted(id), e);
        }
    }

    /**
     * Extracts the issuance timestamp claim from the JWT token.
     *
     * @param token the JWT access token
     * @return the issuance {@link Date}, or {@code null} if the token has no {@code iat}
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public Date extractIssuedAt(String token) {
        return extractAllClaims(token).getIssuedAt();
    }

    /**
     * Extracts the expiration timestamp claim from the JWT token.
     *
     * @param token the JWT access token
     * @return the expiration {@link Date}, or {@code null} if the token has no {@code exp}
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public Date extractExpiration(String token) {
        return extractAllClaims(token).getExpiration();
    }

    /**
     * Checks whether the JWT token has expired.
     *
     * <p>Uses the token's {@code exp} claim compared to the current instant. If the
     * token has no {@code exp}, this method returns {@code false} (a token without
     * expiration is treated as non-expired, though such tokens should not be issued
     * by {@link JwtTokenBuilder}). Note that JJWT's own parser already rejects
     * expired tokens with {@link ExpiredJwtException} when parsing, so this method
     * is only useful for inspecting a token whose expiry has already been tolerated
     * elsewhere.</p>
     *
     * @param token the JWT access token
     * @return {@code true} if the token expiration date is before the current time;
     *         {@code false} otherwise
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public boolean isTokenExpired(String token) {
        Date expiration = extractExpiration(token);
        return expiration != null && expiration.before(new Date());
    }

    /**
     * Parses the JWT and retrieves all verified claims from its payload.
     *
     * <p>Signature, structure, expiry, and issuer are all validated before the
     * payload is returned. This is the single method that performs the actual parse;
     * every other extraction method delegates to it, so calling several extractors
     * in sequence re-verifies the token each time. Prefer this method once and read
     * from the returned {@link Claims} when multiple values are needed.</p>
     *
     * @param token the JWT access token
     * @return the validated {@link Claims} payload; never {@code null}
     * @throws JwtException if the token is invalid, expired, or has an unexpected issuer
     */
    public Claims extractAllClaims(String token) {
        return getParser()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Creates a JWT parser configured with the cryptographic signing key and expected issuer.
     *
     * <p>The parser is rebuilt on every call; it is stateless and thread-safe. If
     * parser construction ever becomes a bottleneck, it can be memoized in a
     * {@code final} field initialized in the constructor.</p>
     *
     * @return the configured {@link JwtParser} instance
     */
    private JwtParser getParser() {
        return Jwts.parser()
                .verifyWith(this.secretKey)
                .requireIssuer(issuer)
                .build();
    }
}