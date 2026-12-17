package com.artelier.api.user.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/**
 * Response containing information about an email address
 * associated with a user account.
 *
 * <p>Indicates whether the email address is primary and whether
 * ownership has been verified.</p>
 *
 * <p><strong>Read-only projection.</strong> Produced by {@code UserEmailMapper}
 * from a {@code UserEmail} entity and never accepted as request input.
 * Mutations go through {@code AddUserEmailRequest} (creation) or
 * {@code SetPrimaryEmailRequest} (primary designation); verification is
 * driven by the token flow, not by this DTO.</p>
 *
 * <p><strong>Flag semantics.</strong> {@code isPrimary} and {@code isVerified}
 * are independent booleans in the payload but coupled by domain rules:
 * a record cannot be {@code isPrimary == true} while
 * {@code isVerified == false}. In practice:</p>
 * <ul>
 *   <li>A newly added email is {@code isPrimary == false, isVerified == false}.</li>
 *   <li>On first successful verification, the email becomes
 *       {@code isVerified == true} and is promoted to primary if the account
 *       had no primary yet.</li>
 *   <li>{@code verifiedAt} is non-{@code null} exactly when
 *       {@code isVerified == true}.</li>
 * </ul>
 *
 * <p><strong>Record component naming.</strong> The accessors generated for
 * {@code boolean} components are {@code isPrimary()} / {@code isVerified()},
 * but the JSON property names depend on the serializer configuration. The
 * schema examples below use {@code isPrimary}/{@code isVerified} explicitly;
 * ensure the web layer's Jackson configuration matches (e.g. via
 * {@code @JsonProperty} or a naming strategy) if clients expect different
 * names.</p>
 *
 * @param id         unique email record identifier
 * @param email      registered email address
 * @param isPrimary  indicates whether this is the primary email
 * @param isVerified indicates whether the email has been verified
 * @param verifiedAt timestamp when the email was verified, or {@code null} if
 *                   not yet verified
 * @param createdAt  timestamp when the email was added
 */
@Schema(
        name = "UserEmailResponse",
        description = "Information about a user's registered email address"
)
public record UserEmailResponse(

        @Schema(
                description = "Unique identifier of the email record",
                example = "550e8400-e29b-41d4-a716-446655440000"
        )
        UUID id,

        @Schema(
                description = "The registered email address string",
                example = "user@example.com"
        )
        String email,

        @Schema(
                description = "Indicates whether this is the primary contact email for the user",
                example = "true"
        )
        boolean isPrimary,

        @Schema(
                description = "Indicates whether ownership of the email has been verified",
                example = "true"
        )
        boolean isVerified,

        @Schema(
                description = "Timestamp when the email address was successfully verified; null until verified",
                example = "2026-11-05T18:30:00Z",
                nullable = true
        )
        Instant verifiedAt,

        @Schema(
                description = "Timestamp when the email record was created",
                example = "2026-11-05T18:00:00Z"
        )
        Instant createdAt

) {
}