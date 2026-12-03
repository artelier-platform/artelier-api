package com.artelier.api.auth.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.util.JwtTokenBuilder;
import com.artelier.api.shared.util.JwtTokenParser;
import com.artelier.api.user.enums.Role;
import io.jsonwebtoken.JwtException;
import lombok.Getter;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Service responsible for the generation, validation, and data extraction
 * for user and session specific JWT tokens within the Artelier application.
 *
 * <p>JWT signing material and lifetimes are sourced from {@link JwtProperties}.
 * Each token purpose uses its own TTL: access tokens are short-lived, refresh
 * tokens are long-lived, and email-verification tokens are medium-lived. The
 * purpose is recorded in the {@code reason} claim and enforced at validation
 * time, so a token issued for one purpose cannot be reused for another.</p>
 *
 * <p><strong>Token purposes.</strong> Three kinds of tokens are issued:</p>
 * <ul>
 *   <li>{@link TokenReason#ACCESS} — carries the user id, session id, and role;
 *       accepted on protected endpoints.</li>
 *   <li>{@link TokenReason#REFRESH} — carries the user id and session id; accepted
 *       only on the refresh endpoint, never as an authorization credential.</li>
 *   <li>{@link TokenReason#EMAIL_VERIFICATION} — carries the user id and the email
 *       address being verified; accepted only on the email-verification endpoint.</li>
 * </ul>
 *
 * <p>All tokens are signed with the same HMAC secret and issuer. Cross-purpose
 * reuse is prevented by the {@code reason} claim, which every consumer must
 * enforce via {@link #validateReason(String, TokenReason)} or
 * {@link #validateToken(String, TokenReason)}.</p>
 *
 * @see JwtTokenBuilder
 * @see JwtTokenParser
 * @see TokenReason
 */
@Service
public class UserJwtService {

    /**
     * Name of the custom claim carrying the user role on access tokens.
     */
    private static final String ROLE_CLAIM = "role";

    /**
     * Name of the custom claim carrying the email address on verification tokens.
     */
    private static final String EMAIL_CLAIM = "email";

    /**
     * HMAC signing secret, shared by all token purposes.
     */
    private final String secret;

    /**
     * Key identifier embedded in the JWT header, used for key rotation.
     */
    private final String keyId;

    /**
     * Issuer claim embedded in every issued token and enforced on parsing.
     */
    private final String issuer;

    /**
     * Access-token lifetime in milliseconds.
     */
    @Getter private final long accessExpirationMs;

    /**
     * Refresh-token lifetime in milliseconds.
     */
    @Getter private final long refreshExpirationMs;

    /**
     * Email-verification-token lifetime in milliseconds.
     */
    @Getter private final long verificationExpirationMs;

    /**
     * Shared parser/validator for all token purposes. Stateless after construction.
     */
    private final JwtTokenParser tokenParser;

    /**
     * Constructs a new {@code UserJwtService} from the bound {@link JwtProperties}
     * and {@link AppProperties}, and initializes the underlying token parser.
     *
     * <p>The signing secret, key id, and per-purpose lifetimes are sourced from
     * {@link JwtProperties}. The issuer is sourced from {@link AppProperties}
     * because it is shared across the application (not exclusive to JWT) and
     * therefore has a single source of truth there.</p>
     *
     * <p>The parser is configured with the same secret and issuer used for signing,
     * so any token produced by this service is verifiable by it. The parser's own
     * {@code expirationMillis} argument is not used for signature verification
     * (expiry is checked against the token's {@code exp} claim), so the access TTL
     * is passed as a nominal value.</p>
     *
     * @param jwt           the strongly-typed JWT configuration bean; must not be {@code null}
     * @param appProperties the application-level configuration providing the issuer;
     *                      must not be {@code null}
     */
    public UserJwtService(JwtProperties jwt, AppProperties appProperties) {
        this.secret = jwt.getSecret();
        this.keyId = jwt.getKeyId();
        this.issuer = appProperties.getJwt().getIssuer();   // ← issuer desde AppProperties

        this.accessExpirationMs = jwt.getAccessExpirationMs();
        this.refreshExpirationMs = jwt.getRefreshExpirationMs();
        this.verificationExpirationMs = jwt.getVerificationExpirationMs();

        this.tokenParser = new JwtTokenParser(secret, accessExpirationMs, issuer);
    }

    /**
     * Generates a signed access token JWT for the given user and session.
     *
     * <p>The token is issued with the following payload:</p>
     * <ul>
     *   <li>{@code iss} — the configured issuer</li>
     *   <li>{@code sub} — the user identifier ({@code userId} as a string)</li>
     *   <li>{@code jti} — the session identifier ({@code sessionId} as a string),
     *       allowing the token to be revoked per session</li>
     *   <li>{@code reason} — {@link TokenReason#ACCESS}, marking the token as valid
     *       only for accessing protected resources</li>
     *   <li>{@code role} — the user's role, so authorization decisions can be made
     *       without an additional database lookup</li>
     *   <li>{@code iat} / {@code exp} — issued-at and expiration, using the
     *       configured short-lived access TTL</li>
     * </ul>
     *
     * <p>The token is signed with the configured secret; its {@code kid} header is
     * set only when a key identifier is configured.</p>
     *
     * @param userId    the identifier of the authenticated user; must not be {@code null}
     * @param sessionId the identifier of the session this token belongs to;
     *                  must not be {@code null}
     * @param role      the role granted to the user for this session;
     *                  must not be {@code null}
     * @return the compact signed JWT access token
     * @throws NullPointerException     if {@code userId}, {@code sessionId}, or
     *                                  {@code role} is {@code null}
     * @throws IllegalArgumentException if the configured secret is shorter than
     *                                  32 bytes
     * @see TokenReason#ACCESS
     * @see #generateRefreshToken(UUID, UUID)
     */
    public String generateAccessToken(UUID userId, UUID sessionId, Role role) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(role, "role must not be null");

        return JwtTokenBuilder.generateToken(
                secret,
                accessExpirationMs,
                issuer,
                keyId,
                userId.toString(),
                sessionId.toString(),
                TokenReason.ACCESS,
                Map.of(ROLE_CLAIM, role.name())
        );
    }

    /**
     * Generates a signed refresh token JWT for the given user and session.
     *
     * <p>The token is issued with the following payload:</p>
     * <ul>
     *   <li>{@code iss} — the configured issuer</li>
     *   <li>{@code sub} — the user identifier ({@code userId} as a string)</li>
     *   <li>{@code jti} — the session identifier ({@code sessionId} as a string),
     *       allowing the refresh token to be revoked per session</li>
     *   <li>{@code reason} — {@link TokenReason#REFRESH}, marking the token as valid
     *       only for obtaining a new access token</li>
     *   <li>{@code iat} / {@code exp} — issued-at and expiration, using the
     *       configured long-lived refresh TTL</li>
     * </ul>
     *
     * <p>Unlike {@link #generateAccessToken(UUID, UUID, Role)}, this token carries
     * no {@code role} claim: a refresh token must never be accepted as an
     * authorization credential on protected resources, only as proof of identity
     * for the refresh endpoint. The {@code reason} claim enforces this at
     * validation time via {@link JwtTokenParser#validateReason(String, TokenReason)}.</p>
     *
     * @param userId    the identifier of the authenticated user; must not be {@code null}
     * @param sessionId the identifier of the session this token belongs to;
     *                  must not be {@code null}
     * @return the compact signed JWT refresh token
     * @throws NullPointerException     if {@code userId} or {@code sessionId} is {@code null}
     * @throws IllegalArgumentException if the configured secret is shorter than
     *                                  32 bytes
     * @see TokenReason#REFRESH
     * @see #generateAccessToken(UUID, UUID, Role)
     */
    public String generateRefreshToken(UUID userId, UUID sessionId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        return JwtTokenBuilder.generateToken(
                secret,
                refreshExpirationMs,
                issuer,
                keyId,
                userId.toString(),
                sessionId.toString(),
                TokenReason.REFRESH
        );
    }

    /**
     * Generates a signed email-verification token JWT for the given user and email.
     *
     * <p>The token is issued with the following payload:</p>
     * <ul>
     *   <li>{@code iss} — the configured issuer</li>
     *   <li>{@code sub} — the user identifier ({@code userId} as a string)</li>
     *   <li>{@code reason} — {@link TokenReason#EMAIL_VERIFICATION}, marking the
     *       token as valid only for verifying the user's email address</li>
     *   <li>{@code email} — the email address being verified, so the verification
     *       endpoint can confirm the address without an extra database lookup and
     *       can reject the token if the address no longer matches the record</li>
     *   <li>{@code iat} / {@code exp} — issued-at and expiration, using the
     *       configured verification TTL (typically 24 hours)</li>
     * </ul>
     *
     * <p>No {@code jti} is set: a verification token is single-purpose and its
     * lifecycle is bounded by its short TTL, so it does not need a session
     * identifier for revocation.</p>
     *
     * @param userId the identifier of the user whose email is being verified;
     *               must not be {@code null}
     * @param email  the email address being verified; must not be {@code null}
     *               or blank
     * @return the compact signed JWT email-verification token
     * @throws NullPointerException     if {@code userId} or {@code email} is
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code email} is blank or the configured
     *                                  secret is shorter than 32 bytes
     * @see TokenReason#EMAIL_VERIFICATION
     */
    public String generateEmailVerificationToken(UUID userId, String email) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(email, "email must not be null");
        if (email.isBlank()) {
            throw new IllegalArgumentException("email must not be blank");
        }

        return JwtTokenBuilder.generateToken(
                secret,
                verificationExpirationMs,
                issuer,
                keyId,
                userId.toString(),
                null,
                TokenReason.EMAIL_VERIFICATION,
                Map.of(EMAIL_CLAIM, email)
        );
    }

    /**
     * Extracts and validates the user identifier from the JWT subject.
     *
     * @param token the JWT token string
     * @return the extracted user {@link UUID}
     * @throws JwtException if the subject claim is missing, empty, or represents
     *                      an invalid UUID format
     */
    public UUID extractUserId(String token) {
        return tokenParser.extractSubjectAsUuid(token);
    }

    /**
     * Extracts and validates the session identifier from the JWT id claim.
     *
     * @param token the JWT token string
     * @return the extracted session {@link UUID}
     * @throws JwtException if the token ID claim is missing, empty, or represents
     *                      an invalid UUID format
     */
    public UUID extractSessionId(String token) {
        return tokenParser.extractIdAsUuid(token);
    }

    /**
     * Extracts the user role from the custom {@code role} claim.
     *
     * @param token the JWT token string
     * @return the parsed {@link Role} enum value; never {@code null}
     * @throws JwtException if the role claim is missing, empty, or does not match
     *                      a valid role enum
     */
    public Role extractRole(String token) {
        String roleStr = tokenParser.extractClaim(token, ROLE_CLAIM, String.class);

        if (roleStr == null || roleStr.isBlank()) {
            throw new JwtException("Role claim is missing or empty in the JWT token");
        }

        try {
            return Role.valueOf(roleStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new JwtException("The role '" + roleStr + "' is not a valid enum value", e);
        }
    }

    /**
     * Extracts the email address from the {@code email} claim.
     *
     * <p>Intended for verification tokens. The returned value can be compared
     * against the current email record to reject tokens issued before an email
     * change.</p>
     *
     * @param token the JWT token string
     * @return the email address carried by the token; never {@code null} or blank
     * @throws JwtException if the token is invalid or the {@code email} claim is
     *                      missing or blank
     */
    public String extractEmail(String token) {
        String email = tokenParser.extractClaim(token, EMAIL_CLAIM, String.class);
        if (email == null || email.isBlank()) {
            throw new JwtException("Email claim is missing or empty in the JWT token");
        }
        return email;
    }

    /**
     * Extracts the token reason from the {@code reason} claim.
     *
     * @param token the JWT token string
     * @return the token reason; never {@code null}
     * @throws JwtException if the token is invalid or the {@code reason} claim is
     *                      missing, blank, or unknown
     */
    public TokenReason extractReason(String token) {
        return tokenParser.extractReason(token);
    }

    /**
     * Enforces that the token was issued for the expected purpose.
     *
     * <p>Use this at every protected entry point to reject cross-purpose token
     * reuse (e.g., a {@code REFRESH} token on an endpoint that expects
     * {@code ACCESS}).</p>
     *
     * @param token    the JWT token string
     * @param expected the required token reason; must not be {@code null}
     * @throws IllegalArgumentException if {@code expected} is {@code null}
     * @throws JwtException             if the token is invalid or its reason does
     *                                  not match {@code expected}
     */
    public void validateReason(String token, TokenReason expected) {
        tokenParser.validateReason(token, expected);
    }

    /**
     * Validates the cryptographic signature, expiration date, issuer, and token
     * reason in a single pass.
     *
     * <p>Returns {@code false} for any failure (invalid signature, expired,
     * malformed, wrong issuer, or a reason that does not match
     * {@code expectedReason}) without distinguishing between them. Use
     * {@link #validateReason(String, TokenReason)} or the underlying parser's
     * throwing methods when the caller needs to know <em>why</em> validation
     * failed.</p>
     *
     * @param token          the JWT token string to validate
     * @param expectedReason the required token reason; must not be {@code null}
     * @return {@code true} if the token is valid and its reason matches
     *         {@code expectedReason}; {@code false} otherwise
     * @throws IllegalArgumentException if {@code expectedReason} is {@code null}
     */
    public boolean validateToken(String token, TokenReason expectedReason) {
        return tokenParser.validateToken(token, expectedReason);
    }
}