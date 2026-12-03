package com.artelier.api.verification.service;

import java.util.UUID;

/**
 * Service contract for issuing and parsing secure JSON Web Tokens (JWT)
 * used during the user email address verification process.
 *
 * <p>The service abstracts the token format and the underlying JWT library from
 * its callers. Business services (
 * {@code com.artelier.api.user.service.UserEmailService}) depend only on this
 * interface and never on JJWT, which keeps the domain portable and makes it
 * possible to rotate the token format (e.g. switch to PASETO) without touching
 * callers.</p>
 *
 * <p><strong>Token semantics.</strong> The token carries two pieces of data:</p>
 * <ul>
 *   <li>the {@code UserEmail} record identifier as its subject ({@code sub});</li>
 *   <li>the email address being verified as a dedicated {@code email} claim.</li>
 * </ul>
 *
 * <p>Using the record identifier as the subject (rather than the email string)
 * prevents a token from being replayed against a re-added address with the same
 * string, because a new record gets a new id and therefore a new scope. Carrying
 * the email address as a separate claim lets the verification endpoint confirm
 * which address is being verified without an extra database lookup, and allows
 * the endpoint to reject the token if the address no longer matches the record
 * (e.g. the user changed their email before clicking the link).</p>
 *
 * <p><strong>Security.</strong> Issued tokens are bearer credentials: the
 * implementation must never log, persist, or echo token material. Failures are
 * reported through {@link com.artelier.api.verification.exception.InvalidEmailVerificationTokenException},
 * which preserves the failure <em>reason</em> but not the token itself.</p>
 *
 * @see com.artelier.api.verification.exception.InvalidEmailVerificationTokenException
 * @see com.artelier.api.user.entity.UserEmail
 */
public interface EmailVerificationTokens {

    /**
     * Issues a signed verification token for the specified email record identifier
     * and email address.
     *
     * <p>The resulting token carries the {@code emailId} as its subject
     * ({@code sub}), the {@code email} as an {@code email} claim, the configured
     * issuer, a key identifier in the header (for key rotation), and an expiration
     * window derived from configuration. The token is signed with the configured
     * secret.</p>
     *
     * <p>The method is stateless: issuing a second token for the same
     * {@code emailId} produces a new token with a fresh {@code iat}/{@code exp}
     * window, and does not invalidate the previous one unless the implementation
     * explicitly tracks outstanding tokens (it is not required to).</p>
     *
     * @param emailId the unique identifier of the email record to be verified;
     *                must not be {@code null}
     * @param email   the email address being verified; must not be {@code null}
     *                or blank
     * @return the compact signed JWT verification token string; never {@code null}
     * @throws NullPointerException     if {@code emailId} or {@code email} is
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code email} is blank
     */
    String issue(UUID emailId, String email);

    /**
     * Parses and validates a JWT verification token, extracting the associated email record identifier.
     *
     * <p>Validation covers signature, structural integrity, expiry, issuer, and
     * the token {@code reason} (it must be
     * {@link com.artelier.api.auth.enums.TokenReason#EMAIL_VERIFICATION}, so
     * tokens issued for other purposes are rejected). Only after the token is
     * proven valid is the subject extracted and decoded as a {@link UUID}. This
     * two-phase behavior is what allows the implementation to report
     * {@link com.artelier.api.verification.exception.InvalidEmailVerificationTokenException.Reason#MALFORMED_SUBJECT}
     * only for tokens whose signature has already been verified, preventing
     * structural information from leaking to untrusted clients.</p>
     *
     * <p>The method never returns {@code null}: a valid token always yields a
     * non-null {@link UUID}, and an invalid one results in
     * {@link com.artelier.api.verification.exception.InvalidEmailVerificationTokenException}
     * (a domain exception, not a raw {@link io.jsonwebtoken.JwtException}) so
     * that callers remain decoupled from JJWT.</p>
     *
     * @param token the JWT verification token string; must not be {@code null}
     *              or blank
     * @return the extracted email record {@link UUID}; never {@code null}
     * @throws com.artelier.api.verification.exception.InvalidEmailVerificationTokenException
     *         if the token is invalid, expired, has a malformed subject, was
     *         issued for a different purpose, or is otherwise unparseable. The
     *         exception preserves the failure reason and, when applicable, the
     *         underlying library exception as its cause.
     */
    UUID parse(String token);
}