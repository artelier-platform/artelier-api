package com.artelier.api.shared.util;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.security.JwtTokenBuilder;

import java.util.Map;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

/**
 * Groups the variable data that describe a token to be issued.
 * Reduces the signature of {@link JwtTokenBuilder#generateToken} without
 * losing the expressiveness of named parameters.
 *
 * <p>Convenience constructors cover the common cases (no claims, no token id,
 * both) so callers rarely need to pass {@code null} explicitly.</p>
 *
 * @param subject  token subject (usually the user ID)
 * @param idToken  unique token identifier (usually the session ID);
 *                 may be {@code null}
 * @param reason   issuance reason; must not be {@code null}
 * @param claims   additional claims; may be {@code null} or empty
 */
public record TokenSpec(
        String subject,
        String idToken,
        TokenReason reason,
        Map<String, Object> claims
) {
    public TokenSpec {
        requireNonNull(reason, "reason");
    }
}