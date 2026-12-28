package com.artelier.api.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * Request payload for authenticating with a Google ID token obtained by the frontend.
 *
 * @param idToken the raw OpenID Connect ID token (JWT) issued by Google
 */
public record GoogleLoginRequest(
        @Schema(
                description = "Google OAuth 2.0 / OpenID Connect ID token (JWT) returned by the client sign-in flow",
                example = "eyJhbGciOiJSUzI1NiIsImtpZCI6Ij..."
        )
        @NotBlank(message = "Google ID token is required")
        String idToken
) {
}