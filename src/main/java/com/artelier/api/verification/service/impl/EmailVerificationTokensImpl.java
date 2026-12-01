package com.artelier.api.verification.service.impl;

import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.util.JwtTokenBuilder;
import com.artelier.api.shared.util.JwtTokenParser;
import com.artelier.api.verification.exception.InvalidEmailVerificationTokenException;
import com.artelier.api.verification.service.EmailVerificationTokens;
import io.jsonwebtoken.JwtException;
import lombok.Getter;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Implementation of {@link EmailVerificationTokens} responsible for issuing and parsing
 * secure JSON Web Tokens (JWT) used for verifying user email addresses.
 *
 * <p>Signing material and lifetime are sourced from {@link JwtProperties}; the issuer
 * identifier is sourced from {@link AppProperties#getJwt()}, and the token lifetime
 * is sourced from {@link AppProperties#getMail()}. Note that the lifetime is
 * <em>not</em> read from {@link JwtProperties} even though this class historically
 * referenced that type; the source of truth is the mail configuration, because the
 * verification token's lifetime is a mail-flow concern, not a general JWT concern.</p>
 *
 * <p>Any {@link JwtException} raised by the underlying JWT library is translated into
 * a domain-specific {@link InvalidEmailVerificationTokenException}, keeping callers
 * (e.g. {@code UserEmailServiceImpl#verifyEmail}) decoupled from JJWT and giving
 * {@code GlobalExceptionHandler} a uniform {@code ArtelierException} to dispatch on.</p>
 *
 * <p>This bean is stateless after construction: the configuration values are read
 * once in the constructor and the {@link JwtTokenParser} is created eagerly. The
 * class is therefore thread-safe and suitable as a singleton Spring bean.</p>
 *
 * <p><strong>Security note:</strong> the raw token is a bearer credential. This
 * implementation never logs, stores, or echoes the token material; only the
 * {@link InvalidEmailVerificationTokenException.Reason reason} for a failure is
 * preserved for diagnostics.</p>
 *
 * @see EmailVerificationTokens
 * @see JwtProperties
 * @see AppProperties
 * @see JwtTokenBuilder
 * @see JwtTokenParser
 */
@Service
public class EmailVerificationTokensImpl implements EmailVerificationTokens {

    /**
     * HMAC signing secret used to sign and verify tokens. Sourced from
     * {@link JwtProperties#getSecret()}.
     */
    private final String secret;

    /**
     * Key identifier embedded in the JWT header so that verifiers can select the
     * correct key during rotation. Sourced from {@link JwtProperties#getKeyId()}.
     */
    private final String keyId;

    /**
     * Issuer claim ({@code iss}) embedded in issued tokens and enforced on
     * verification. Sourced from {@link AppProperties#getJwt()}.
     */
    private final String issuer;

    /**
     * Token lifetime in milliseconds, used both as the {@code exp} claim on issued
     * tokens and as the clock-skew/expiry threshold on verification. Sourced from
     * {@link AppProperties#getMail()}, <em>not</em> from {@link JwtProperties}, even
     * though the field name suggests otherwise.
     */
    @Getter
    private final long expirationMs;

    /**
     * Stateless parser/validator used to verify signatures, expiry, and issuer,
     * and to extract the token subject. Constructed once in the constructor so
     * that verification does not re-read configuration per call.
     */
    private final JwtTokenParser tokenParser;

    /**
     * Constructs a new {@code EmailVerificationTokensImpl} from bound configuration
     * and initializes the underlying token parser.
     *
     * <p>The configuration is captured once at construction time; later changes to
     * the bound properties will <em>not</em> be reflected by this bean. This is
     * intentional for a singleton Spring bean and keeps verification deterministic
     * for the lifetime of the application context.</p>
     *
     * @param jwt the JWT signing configuration; must not be {@code null} and must
     *            provide a non-null secret and key id
     * @param app the application-level configuration providing the issuer and the
     *            verification token lifetime; must not be {@code null} and must
     *            expose a non-null {@code app.jwt.issuer} and a positive
     *            {@code app.mail.verificationExpirationMs}
     */
    public EmailVerificationTokensImpl(JwtProperties jwt, AppProperties app) {
        this.secret = jwt.getSecret();
        this.keyId = jwt.getKeyId();
        this.issuer = app.getJwt().getIssuer();
        this.expirationMs = app.getMail().getVerificationExpirationMs();
        this.tokenParser = new JwtTokenParser(secret, expirationMs, issuer);
    }

    /**
     * Issues a signed JWT verification token for a specific email record identifier.
     *
     * <p>The resulting token carries the {@code emailId} as its subject ({@code sub}),
     * the configured issuer ({@code iss}), the configured key id in the header
     * ({@code kid}), and an expiration {@code exp} computed from
     * {@link #getExpirationMs()}. The token is signed with the configured HMAC
     * secret.</p>
     *
     * <p>The method is stateless and does not persist anything; a new token with a
     * new {@code iat}/{@code exp} window is produced on every call, even for the
     * same {@code emailId}.</p>
     *
     * @param emailId the unique identifier of the email record; must not be
     *                {@code null}
     * @return the compact signed JWT verification token string; never {@code null}
     * @throws IllegalArgumentException if {@code emailId} is {@code null}
     */
    @Override
    public String issue(UUID emailId) {
        return JwtTokenBuilder.generateToken(
                secret,
                expirationMs,
                issuer,
                keyId,
                emailId.toString()
        );
    }

    /**
     * Parses and validates a JWT verification token, extracting the associated email
     * record identifier.
     *
     * <p>Validation is performed in two distinct phases so that the failure reason
     * reported to the caller is precise:</p>
     * <ol>
     *   <li><strong>Signature / structure / expiry / issuer validation</strong> via
     *       {@link JwtTokenParser#validateToken(String)}. Any failure (bad signature,
     *       malformed compact serialization, expired {@code exp}, wrong {@code iss})
     *       is mapped to
     *       {@link InvalidEmailVerificationTokenException.Reason#INVALID_OR_EXPIRED}.
     *       Note that {@code validateToken} is expected to return {@code false}
     *       rather than throw for malformed input; if the underlying parser ever
     *       changes to throw on malformed input, this branch must be updated to
     *       catch the corresponding exception and map it to the same reason.</li>
     *   <li><strong>Subject extraction and decoding</strong> via
     *       {@link JwtTokenParser#extractSubjectAsUuid(String)}. If the signature is
     *       valid but the subject is not a well-formed UUID, the
     *       {@link IllegalArgumentException} is wrapped and mapped to
     *       {@link InvalidEmailVerificationTokenException.Reason#MALFORMED_SUBJECT}.</li>
     * </ol>
     *
     * <p>This two-phase approach guarantees that a caller never receives a
     * {@code MALFORMED_SUBJECT} reason for a token whose signature was not already
     * proven valid, which is important for not leaking information about token
     * structure to untrusted clients.</p>
     *
     * <p><strong>Clock skew:</strong> expiry is enforced using the clock-skew
     * tolerance configured inside {@link JwtTokenParser}. Tokens are therefore
     * accepted for a short grace period after their nominal {@code exp}, which is
     * why the reason is named {@code INVALID_OR_EXPIRED} rather than simply
     * {@code EXPIRED}.</p>
     *
     * @param token the JWT verification token string; must not be {@code null} or
     *              blank
     * @return the extracted email record {@link UUID}; never {@code null}
     * @throws InvalidEmailVerificationTokenException if the token is invalid,
     *         expired, or contains a malformed subject. The exception's
     *         {@link InvalidEmailVerificationTokenException#getReason() reason}
     *         discriminates between the two cases and the original library
     *         exception (if any) is preserved as the cause.
     */
    @Override
    public UUID parse(String token) {
        boolean isValid = tokenParser.validateToken(token);
        if (!isValid) {
            throw new InvalidEmailVerificationTokenException(
                    InvalidEmailVerificationTokenException.Reason.INVALID_OR_EXPIRED,
                    null
            );
        }

        try {
            return tokenParser.extractSubjectAsUuid(token);
        } catch (IllegalArgumentException e) {
            throw new InvalidEmailVerificationTokenException(
                    InvalidEmailVerificationTokenException.Reason.MALFORMED_SUBJECT,
                    e
            );
        }
    }
}