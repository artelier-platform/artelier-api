package com.artelier.api.user.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Request used to add an email address to an existing user account.
 *
 * <p>The email address must be valid and globally unique.
 * A newly added email address starts as unverified and cannot
 * be used for authentication until verification is completed.</p>
 *
 * <p>The maximum number of email addresses per account is three,
 * including the primary email address.</p>
 *
 * <p><strong>Normalization.</strong> The canonical (compact) constructor trims
 * the input and lower-cases it using {@link Locale#ROOT}. This guarantees that
 * the string reaching the service layer is already in the form used for
 * persistence and uniqueness comparison, and avoids locale-sensitive
 * lower-casing bugs (e.g. the Turkish dotless 'i'). If {@code email} is
 * {@code null}, it is left as {@code null} so that {@code @NotBlank} can report
 * the appropriate violation instead of being masked by the normalizer.</p>
 *
 * <p><strong>Uniqueness.</strong> Uniqueness is global (across all users,
 * verified or not) and is enforced by the service and the database; this DTO
 * only performs syntactic validation.</p>
 *
 * @param email email address to add (required, maximum 254 characters)
 */
@Schema(description = "Request used to add an email address to the authenticated user's account")
public record AddUserEmailRequest(

        @Schema(
                description = "Email address to add to the account. Must be globally unique.",
                example = "secondary@example.com",
                maxLength = 254,
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotBlank
        @Email
        @Size(max = 254)
        String email

) {

    /**
     * Compact constructor: normalizes {@code email} to its canonical form
     * (trimmed, lower-cased with {@link Locale#ROOT}) while preserving
     * {@code null} so that bean-validation constraints remain meaningful.
     */
    public AddUserEmailRequest {
        email = email == null
                ? null
                : email.trim().toLowerCase(Locale.ROOT);
    }
}