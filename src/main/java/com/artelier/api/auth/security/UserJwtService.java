package com.artelier.api.auth.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.security.JwtTokenBuilder;
import com.artelier.api.shared.security.JwtTokenParser;
import com.artelier.api.shared.security.TokenSpec;
import com.artelier.api.user.enums.Role;
import io.jsonwebtoken.JwtException;
import lombok.Getter;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

import static com.artelier.api.shared.util.Arguments.requireNonBlank;
import static com.artelier.api.shared.util.Arguments.requireNonNull;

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

    private static final String USER_ID_REQUIRED = "userId";

    private static final String SESSION_ID_REQUIRED = "sessionId";

    private static final String ROLE_REQUIRED = "role";

    private static final String EMAIL_REQUIRED = "email";

    private static final String EMAIL_NOT_BLANK = "email";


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
     * Password-reset-token lifetime in milliseconds.
     */
    @Getter private final long passwordResetExpirationMs;

    /**
     * Shared parser/validator for all token purposes. Stateless after construction.
     */
    private final JwtTokenParser tokenParser;

    /**
     * Constructs a new {@code UserJwtService} from the bound {@link JwtProperties}
     * and {@link AppProperties}, and initializes the underlying token parser.
     *
     * @param jwt the strongly-typed JWT configuration bean; must not be {@code null}
     */
    public UserJwtService(JwtProperties jwt) {
        this.secret = jwt.getSecret();
        this.keyId = jwt.getKeyId();
        this.issuer = jwt.getIssuer();

        this.accessExpirationMs = jwt.getAccessExpirationMs();
        this.refreshExpirationMs = jwt.getRefreshExpirationMs();
        this.verificationExpirationMs = jwt.getVerificationExpirationMs();
        this.passwordResetExpirationMs = jwt.getPasswordResetExpirationMs();

        this.tokenParser = new JwtTokenParser(secret, accessExpirationMs, issuer);
    }

    /**
     * Generates a signed access token JWT for the given user and session.
     *
     * @param userId    the identifier of the authenticated user; must not be {@code null}
     * @param sessionId the identifier of the session this token belongs to;
     *                  must not be {@code null}
     * @param role      the role granted to the user for this session;
     *                  must not be {@code null}
     * @return the compact signed JWT access token
     */
    public String generateAccessToken(UUID userId, UUID sessionId, Role role) {
        requireNonNull(userId, USER_ID_REQUIRED);
        requireNonNull(sessionId, SESSION_ID_REQUIRED);
        requireNonNull(role, ROLE_REQUIRED);

        TokenSpec spec = new TokenSpec(
                userId.toString(),
                sessionId.toString(),
                TokenReason.ACCESS,
                Map.of(ROLE_CLAIM, role.name()));

        return JwtTokenBuilder.generateToken(
                secret,
                accessExpirationMs,
                issuer,
                keyId,
                spec);
    }

    /**
     * Generates a signed refresh token JWT for the given user and session.
     *
     * @param userId    the identifier of the authenticated user; must not be {@code null}
     * @param sessionId the identifier of the session this token belongs to;
     *                  must not be {@code null}
     * @return the compact signed JWT refresh token
     */
    public String generateRefreshToken(UUID userId, UUID sessionId) {
        requireNonNull(userId, USER_ID_REQUIRED);
        requireNonNull(sessionId, SESSION_ID_REQUIRED);

        TokenSpec spec = new TokenSpec(
                userId.toString(),
                sessionId.toString(),
                TokenReason.REFRESH,
                null);

        return JwtTokenBuilder.generateToken(
                secret,
                refreshExpirationMs,
                issuer,
                keyId,
                spec);
    }

    /**
     * Generates a signed email-verification token JWT for the given user and email.
     *
     * @param userId the identifier of the user whose email is being verified;
     *               must not be {@code null}
     * @param email  the email address being verified; must not be {@code null}
     *               or blank
     * @return the compact signed JWT email-verification token
     */
    public String generateEmailVerificationToken(UUID userId, String email) {
        requireNonNull(userId, USER_ID_REQUIRED);
        requireNonNull(email, EMAIL_REQUIRED);
        requireNonBlank(email, EMAIL_NOT_BLANK);

        TokenSpec spec = new TokenSpec(
                userId.toString(),
                null,
                TokenReason.EMAIL_VERIFICATION,
                Map.of(EMAIL_CLAIM, email));

        return JwtTokenBuilder.generateToken(
                secret,
                verificationExpirationMs,
                issuer,
                keyId,
                spec);
    }

    /**
     * Generates a signed password-reset token JWT for the given user.
     *
     * <p>The token carries the user identifier and the
     * {@link TokenReason#PASSWORD_RESET} purpose. It does not contain
     * session information and cannot be used as an access or refresh token.</p>
     *
     * @param userId the identifier of the user requesting password recovery;
     *               must not be {@code null}
     * @return the compact signed JWT password-reset token
     */
    public String generatePasswordResetToken(UUID userId) {
        requireNonNull(userId, USER_ID_REQUIRED);

        TokenSpec spec = new TokenSpec(
                userId.toString(),
                UUID.randomUUID().toString(),
                TokenReason.PASSWORD_RESET,
                null
        );

        return JwtTokenBuilder.generateToken(
                secret,
                passwordResetExpirationMs,
                issuer,
                keyId,
                spec
        );
    }

    public UUID extractUserId(String token) {
        return tokenParser.extractSubjectAsUuid(token);
    }

    public UUID extractTokenId(String token) {
        return tokenParser.extractIdAsUuid(token);
    }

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

    public String extractEmail(String token) {
        String email = tokenParser.extractClaim(token, EMAIL_CLAIM, String.class);
        if (email == null || email.isBlank()) {
            throw new JwtException("Email claim is missing or empty in the JWT token");
        }
        return email;
    }

    public TokenReason extractReason(String token) {
        return tokenParser.extractReason(token);
    }

    public void validateReason(String token, TokenReason expected) {
        tokenParser.validateReason(token, expected);
    }

    public boolean validateToken(String token, TokenReason expectedReason) {
        return tokenParser.validateToken(token, expectedReason);
    }
}