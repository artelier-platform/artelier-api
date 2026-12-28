package com.artelier.api.auth.model;

/**
 * Verified OpenID Connect claims extracted from a Google ID token.
 *
 * @param subject       the stable unique Google user identifier ({@code sub})
 * @param email         the user's email address from Google
 * @param emailVerified whether Google has verified ownership of the email address
 * @param fullName      the user's full display name ({@code name}), may be {@code null}
 * @param givenName     the user's first name ({@code given_name}), may be {@code null}
 * @param familyName    the user's last name ({@code family_name}), may be {@code null}
 */
public record GoogleTokenClaims(
        String subject,
        String email,
        boolean emailVerified,
        String fullName,
        String givenName,
        String familyName
) {
}