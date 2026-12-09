package com.artelier.api.user.dto.response;

import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response containing the profile information of a user.
 *
 * <p>Includes personal information, phone verification status,
 * profile image, account status, assigned role, registered email
 * addresses, and account creation timestamp.</p>
 *
 * <p>Sensitive authentication information, such as password hashes
 * and refresh token hashes, is never included.</p>
 *
 * <p><strong>Read-only projection.</strong> This record is produced by
 * {@code UserMapper} from a {@link User} entity and is never accepted as request
 * input. None of its fields are writable through the API; profile mutations go
 * through {@link UpdateUserProfileRequest}.</p>
 *
 * <p><strong>Nullability.</strong> {@code phoneVerifiedAt} is {@code null} until
 * the phone number has been verified. {@code profileImageUrl} is {@code null} if
 * the user has not uploaded an image. All other fields are expected to be
 * non-{@code null} for a persisted user; {@code emails} is never {@code null} but
 * may be empty (though a persisted user always has at least one email by the
 * account invariants).</p>
 *
 * @param id               unique user identifier
 * @param username         unique username
 * @param firstName        user's first name
 * @param lastName         user's last name
 * @param phoneCountryCode international phone country calling code
 * @param phoneNumber      user's phone number
 * @param profileImageUrl  user's profile image URL, or {@code null} if not set
 * @param status           current account status
 * @param role             assigned user role
 * @param emails           email addresses associated with the account; never
 *                         {@code null}, possibly empty
 * @param createdAt        account creation timestamp
 */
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
                example = "Geronimo01"
        )
        String username,

        @Schema(
                description = "First name of the user",
                example = "Geronimo"
        )
        String firstName,

        @Schema(
                description = "Last name of the user",
                example = "Rodriguez"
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