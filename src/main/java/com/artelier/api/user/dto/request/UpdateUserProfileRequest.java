package com.artelier.api.user.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request used to update the personal information of the authenticated user.
 *
 * <p>All fields are optional, allowing partial profile updates.
 * Fields omitted or set to null must remain unchanged.</p>
 *
 * <p>The username, email addresses, phone number, account status,
 * and assigned role cannot be modified through this request.</p>
 *
 * <p><strong>Partial-update semantics.</strong> A {@code null} field means
 * "leave unchanged", not "clear". This is intentional: JSON {@code null} and
 * absent fields are treated identically by the service, so clients cannot use
 * this request to blank out a value. If clearing a field becomes a requirement
 * (e.g. removing the profile image), a dedicated request or a sentinel value
 * should be introduced rather than overloading {@code null}.</p>
 *
 * <p><strong>Whitespace-only values.</strong> The {@code @Pattern(regexp =
 * ".*\\S.*")} constraint rejects strings that contain no non-whitespace
 * character, complementing {@code @Size(min = 1)} which only checks length.
 * This prevents updates that would replace a name with whitespace.</p>
 *
 * <p><strong>URL validation is intentionally loose.</strong> {@code profileImageUrl}
 * is only length-checked here; structural validation (scheme, host) belongs to
 * the storage integration and is performed when the asset is actually
 * referenced. This keeps the DTO agnostic of the current storage provider
 * (Cloudinary or otherwise).</p>
 *
 * @param firstName      updated first name (maximum 58 characters), or
 *                       {@code null} to leave unchanged
 * @param lastName       updated last name (maximum 34 characters), or
 *                       {@code null} to leave unchanged
 * @param profileImageUrl updated profile image URL (maximum 500 characters),
 *                       or {@code null} to leave unchanged
 */
@Schema(description = "Request used to update the authenticated user's profile")
public record UpdateUserProfileRequest(

        @Schema(
                description = "Updated first name",
                example = "Geronimo",
                maxLength = 58
        )
        @Size(min = 1, max = 58)
        @Pattern(regexp = ".*\\S.*")
        String firstName,

        @Schema(
                description = "Updated last name",
                example = "Rodriguez",
                maxLength = 34
        )
        @Size(min = 1, max = 34)
        @Pattern(regexp = ".*\\S.*")
        String lastName,

        @Schema(
                description = "Updated profile image URL",
                example = "https://res.cloudinary.com/example/image/upload/profile.jpg",
                maxLength = 500
        )
        @Size(max = 500)
        String profileImageUrl

) { }