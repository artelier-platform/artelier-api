package com.artelier.api.verification.service.impl;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.verification.exception.InvalidEmailVerificationTokenException;
import com.artelier.api.verification.service.EmailVerificationTokens;
import io.jsonwebtoken.JwtException;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

/**
 * Implementation of {@link EmailVerificationTokens} responsible for issuing and parsing
 * secure JSON Web Tokens (JWT) used for verifying user email addresses.
 *
 * <p>All token signing, parsing, and reason validation is delegated to
 * {@link UserJwtService}, which is the single source of truth for JWT issuance in the
 * application. This class only translates between the domain-specific
 * {@link EmailVerificationTokens} contract and the generic token service, and maps
 * library-level {@link JwtException}s into the domain-specific
 * {@link InvalidEmailVerificationTokenException} so that callers (e.g.
 * {@code UserEmailServiceImpl#verifyEmail}) remain decoupled from JJWT.</p>
 *
 * <p>Because {@link UserJwtService} already enforces the
 * {@link TokenReason#EMAIL_VERIFICATION} reason on parse, a token issued for any other
 * purpose (access, refresh) is rejected here as well. The purpose check is therefore
 * centralized and cannot drift between the two services.</p>
 *
 * <p>This bean is stateless after construction: it holds only the injected
 * {@link UserJwtService} reference. It is thread-safe and suitable as a singleton
 * Spring bean.</p>
 *
 * <p><strong>Security note:</strong> the raw token is a bearer credential. This
 * implementation never logs, stores, or echoes the token material; only the
 * {@link InvalidEmailVerificationTokenException.Reason reason} for a failure is
 * preserved for diagnostics.</p>
 *
 * @see EmailVerificationTokens
 * @see UserJwtService
 */
@Service
public class EmailVerificationTokensImpl implements EmailVerificationTokens {

    /**
     * Generic JWT service used to issue and parse verification tokens. The service
     * owns the signing secret, key id, issuer, and per-purpose lifetimes, so this
     * class does not read configuration directly.
     */
    private final UserJwtService userJwtService;

    /**
     * Constructs a new {@code EmailVerificationTokensImpl}.
     *
     * @param userJwtService the JWT service used to issue and parse verification
     *                       tokens; must not be {@code null}
     */
    public EmailVerificationTokensImpl(UserJwtService userJwtService) {
        this.userJwtService = userJwtService;
    }

    /**
     * Issues a signed JWT verification token for a specific email record identifier
     * and email address.
     *
     * <p>Delegates to
     * {@link UserJwtService#generateEmailVerificationToken(UUID, String)}, which
     * produces a token carrying the {@code reason} claim
     * ({@link TokenReason#EMAIL_VERIFICATION}), the {@code emailId} as its subject,
     * the {@code email} as an {@code email} claim, and a TTL derived from
     * {@code jwt.verification-expiration-hours}.</p>
     *
     * <p>The method is stateless and does not persist anything; a new token with a
     * new {@code iat}/{@code exp} window is produced on every call, even for the
     * same {@code emailId} and {@code email}.</p>
     *
     * @param emailId the unique identifier of the email record; must not be
     *                {@code null}
     * @param email   the email address being verified; must not be {@code null}
     *                or blank
     * @return the compact signed JWT verification token string; never {@code null}
     * @throws NullPointerException     if {@code emailId} or {@code email} is
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code email} is blank
     */
    @Override
    public String issue(UUID emailId, String email) {
        Objects.requireNonNull(emailId, "emailId must not be null");
        Objects.requireNonNull(email, "email must not be null");
        if (email.isBlank()) {
            throw new IllegalArgumentException("email must not be blank");
        }

        return userJwtService.generateEmailVerificationToken(emailId, email);
    }

    /**
     * Parses and validates a JWT verification token, extracting the associated email
     * record identifier.
     *
     * <p>Validation is performed in two distinct phases so that the failure reason
     * reported to the caller is precise:</p>
     * <ol>
     *   <li><strong>Signature, structure, expiry, issuer, and reason validation</strong>
     *       via {@link UserJwtService#validateReason(String, TokenReason)} with
     *       {@link TokenReason#EMAIL_VERIFICATION}. Any failure (bad signature,
     *       malformed compact serialization, expired {@code exp}, wrong {@code iss},
     *       or a token issued for another purpose) is mapped to
     *       {@link InvalidEmailVerificationTokenException.Reason#INVALID_OR_EXPIRED}.
     *       This also implicitly rejects an {@code ACCESS} or {@code REFRESH} token
     *       presented at the verification endpoint, which is the primary defense
     *       against cross-purpose token reuse.</li>
     *   <li><strong>Subject extraction and decoding</strong> via
     *       {@link UserJwtService#extractUserId(String)}. If the token is otherwise
     *       valid but the subject is not a well-formed UUID, the resulting
     *       {@link JwtException} is wrapped and mapped to
     *       {@link InvalidEmailVerificationTokenException.Reason#MALFORMED_SUBJECT}.</li>
     * </ol>
     *
     * <p>This two-phase approach guarantees that a caller never receives a
     * {@code MALFORMED_SUBJECT} reason for a token whose signature was not already
     * proven valid, which is important for not leaking information about token
     * structure to untrusted clients.</p>
     *
     * <p><strong>Clock skew:</strong> expiry is enforced using the clock-skew
     * tolerance configured inside {@link UserJwtService}. Tokens are therefore
     * accepted for a short grace period after their nominal {@code exp}, which is
     * why the reason is named {@code INVALID_OR_EXPIRED} rather than simply
     * {@code EXPIRED}.</p>
     *
     * @param token the JWT verification token string; must not be {@code null} or
     *              blank
     * @return the extracted email record {@link UUID}; never {@code null}
     * @throws InvalidEmailVerificationTokenException if the token is invalid,
     *         expired, of the wrong purpose, or contains a malformed subject. The
     *         exception's {@link InvalidEmailVerificationTokenException#getReason()
     *         reason} discriminates between the cases and the original library
     *         exception (if any) is preserved as the cause.
     */
    @Override
    public UUID parse(String token) {
        try {
            userJwtService.validateReason(token, TokenReason.EMAIL_VERIFICATION);
        } catch (JwtException | IllegalArgumentException e) {
            throw new InvalidEmailVerificationTokenException(
                    InvalidEmailVerificationTokenException.Reason.INVALID_OR_EXPIRED,
                    e
            );
        }

        try {
            return userJwtService.extractUserId(token);
        } catch (JwtException e) {
            throw new InvalidEmailVerificationTokenException(
                    InvalidEmailVerificationTokenException.Reason.MALFORMED_SUBJECT,
                    e
            );
        }
    }
}