package com.artelier.api.auth.dto.response;

import com.artelier.api.user.dto.response.UserProfileResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import org.springframework.lang.NonNull;

/**
 * Response returned after successful authentication or session token issuance.
 *
 * <p>Contains the JWT access token (purpose {@code ACCESS}), the session refresh
 * token (purpose {@code REFRESH}), scheme metadata, access token lifetime in
 * seconds, and the authenticated user's profile.</p>
 *
 * <p>Tokens are sensitive credentials and must never be logged or exposed in
 * application logs.</p>
 *
 * @param accessToken  JWT access token ({@code TokenReason.ACCESS}) used to authorize API requests
 * @param refreshToken JWT refresh token ({@code TokenReason.REFRESH}) used to renew the session
 * @param tokenType    authentication scheme for the access token (defaults to {@code "Bearer"})
 * @param expiresIn    access token lifetime in seconds (derived from {@code accessExpirationMs})
 * @param user         authenticated user's profile information
 */
@Schema(
        name = "AuthResponse",
        description = "Authentication response containing access/refresh tokens and user profile"
)
@Builder
public record AuthResponse(

        @Schema(
                description = "JWT access token for protected endpoints (TokenReason.ACCESS)",
                example = "eyJhbGciOiJIUzI1NiJ9.example",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        String accessToken,

        @Schema(
                description = "JWT refresh token for session renewal (TokenReason.REFRESH)",
                example = "eyJhbGciOiJIUzI1NiJ9.refreshExample",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        String refreshToken,

        @Schema(
                description = "Authentication scheme for the access token",
                example = "Bearer",
                defaultValue = "Bearer",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        String tokenType,

        @Schema(
                description = "Access token lifetime in seconds",
                example = "900",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        long expiresIn,

        @Schema(
                description = "Authenticated user's profile information",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        UserProfileResponse user

) {

    public AuthResponse {
        if (tokenType == null || tokenType.isBlank()) {
            tokenType = "Bearer";
        }
    }

    /**
     * Helper factory to build {@code AuthResponse} directly from millisecond lifetimes
     * (such as {@code userJwtService.getAccessExpirationMs()}).
     */
    public static AuthResponse of(
            String accessToken,
            String refreshToken,
            long accessExpirationMs,
            UserProfileResponse user
    ) {
        return new AuthResponse(
                accessToken,
                refreshToken,
                "Bearer",
                accessExpirationMs / 1_000L,
                user
        );
    }

    @Override
    @NonNull
    public String toString() {
        return "AuthResponse[accessToken=***, refreshToken=***"
                + ", tokenType=" + tokenType
                + ", expiresIn=" + expiresIn
                + ", user=" + user + "]";
    }
}