package com.artelier.api.user.dto.response;

import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(
        name = "UserProfileResponse",
        description = "User profile information"
)
public record UserProfileResponse(
        @Schema(
                description = "Unique identifier of the user",
                example = "550e8400-e29b-41d4-a716-446655440000"
        )
        UUID id,
        @Schema(
                description = "Unique username of the user",
                example = "johndoe"
        )
        String username,
        @Schema(
                description = "First name of the user",
                example = "John"
        )
        String firstName,
        @Schema(
                description = "Last name of the user",
                example = "Doe"
        )
        String lastName,
        @Schema(
                description = "International phone country calling code",
                example = "+57"
        )
        String phoneCountryCode,
        @Schema(
                description = "Phone number of the user, without the country code",
                example = "3001234567"
        )
        String phoneNumber,
        @Schema(
                description = "Profile image URL; null if the user has not uploaded an image",
                example = "https://res.cloudinary.com/example/image/upload/profile.jpg",
                nullable = true
        )
        String profileImageUrl,
        @Schema(
                description = "Current account status",
                example = "ACTIVE"
        )
        UserStatus status,
        @Schema(
                description = "Role assigned to the user",
                example = "BUYER"
        )
        Role role,
        @Schema(description = "Email addresses associated with the user")
        List<UserEmailResponse> emails,
        @Schema(
                description = "Timestamp when the account was created",
                example = "2026-11-05T18:00:00Z"
        )
        Instant createdAt
) {
}