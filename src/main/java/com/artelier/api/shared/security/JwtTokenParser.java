package com.artelier.api.shared.security;

import com.artelier.api.auth.enums.TokenReason;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;

import javax.crypto.SecretKey;
import java.nio.charset.Charset;
import java.time.Instant;
import java.util.UUID;

/**
 * Utility parser class extending {@link JwtCore} to validate JSON Web Tokens (JWT),
 * verify signatures and issuers, and extract specific claims or standard token payloads
 * with type-safe conversion support.
 *
 * <p>The parser is configured on demand (via {@link #getParser()}) with the derived
 * {@link SecretKey} and the expected issuer. Every extraction method reparses the
 * token: there is no in-memory cache, so the cost is one signature verification per
 * call. Callers that need several claims should obtain {@link Claims} once via
 * {@link #extractAllClaims(String)} and read from it.</p>
 *
 * <p><strong>Token reason.</strong> Every token emitted by {@link JwtTokenBuilder}
 * carries a {@code reason} claim (see {@link TokenReason}) describing its purpose.
 * Use {@link #extractReason(String)} to read it and
 * {@link #validateReason(String, TokenReason)} to enforce that a given token is
 * being used only for the purpose it was issued for.</p>
 *
 * @see JwtCore
 * @see JwtTokenBuilder
 * @see TokenReason
 */
public class JwtTokenParser extends JwtCore {

    public static final String REASON_CLAIM = "reason";

    public JwtTokenParser(String secret, Charset charset, long expirationMillis, String issuer) {
        super(secret, charset, expirationMillis, issuer);
    }

    public JwtTokenParser(String secret, long expirationMillis, String issuer) {
        super(secret, expirationMillis, issuer);
    }

    public boolean validateToken(String token, TokenReason expected) {
        if (expected == null) {
            throw new IllegalArgumentException("Expected reason cannot be null");
        }
        try {
            Claims claims = getParser().parseSignedClaims(token).getPayload();
            String rawReason = claims.get(REASON_CLAIM, String.class);
            return expected.name().equals(rawReason);
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public void validateTokenOrThrow(String token) {
        getParser().parseSignedClaims(token);
    }

    public Object extractClaim(String token, String claim) {
        if (claim == null || claim.isEmpty()) {
            throw new IllegalArgumentException("Claim cannot be null or empty");
        }
        return extractAllClaims(token).get(claim);
    }

    public <T> T extractClaim(String token, String claim, Class<T> requiredType) {
        if (claim == null || claim.isEmpty()) {
            throw new IllegalArgumentException("Claim cannot be null or empty");
        }
        return extractAllClaims(token).get(claim, requiredType);
    }

    public TokenReason extractReason(String token) {
        String raw = extractClaim(token, REASON_CLAIM, String.class);
        if (raw == null || raw.isBlank()) {
            throw new JwtException("Token does not contain a valid 'reason' claim.");
        }
        try {
            return TokenReason.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new JwtException("Unknown token reason: %s".formatted(raw), e);
        }
    }

    public void validateReason(String token, TokenReason expected) {
        if (expected == null) {
            throw new IllegalArgumentException("Expected reason cannot be null");
        }
        TokenReason actual = extractReason(token);
        if (actual != expected) {
            throw new JwtException(
                    "Unexpected token reason: expected %s but got %s"
                            .formatted(expected.name(), actual.name())
            );
        }
    }

    public String extractSubject(String token) {
        return extractAllClaims(token).getSubject();
    }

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

    public String extractId(String token) {
        return extractAllClaims(token).getId();
    }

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
     * Extracts the issuance timestamp claim as an {@link Instant}.
     *
     * @param token the JWT access token
     * @return the issuance {@link Instant}, or {@code null} if the token has no {@code iat}
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public Instant extractIssuedAt(String token) {
        var issuedAt = extractAllClaims(token).getIssuedAt();
        return issuedAt == null ? null : issuedAt.toInstant();
    }

    /**
     * Extracts the expiration timestamp claim as an {@link Instant}.
     *
     * @param token the JWT access token
     * @return the expiration {@link Instant}, or {@code null} if the token has no {@code exp}
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public Instant extractExpiration(String token) {
        var expiration = extractAllClaims(token).getExpiration();
        return expiration == null ? null : expiration.toInstant();
    }

    /**
     * Checks whether the JWT token has expired.
     *
     * @param token the JWT access token
     * @return {@code true} if the token expiration date is before the current time;
     *         {@code false} otherwise
     * @throws JwtException if the token is invalid or cannot be parsed
     */
    public boolean isTokenExpired(String token) {
        Instant expiration = extractExpiration(token);
        return expiration != null && expiration.isBefore(Instant.now());
    }

    public Claims extractAllClaims(String token) {
        return getParser()
                .parseSignedClaims(token)
                .getPayload();
    }

    private JwtParser getParser() {
        return Jwts.parser()
                .verifyWith(this.secretKey)
                .requireIssuer(issuer)
                .build();
    }
}