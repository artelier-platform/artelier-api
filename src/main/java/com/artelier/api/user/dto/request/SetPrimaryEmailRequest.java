package com.artelier.api.user.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Request used to change the primary email address of the authenticated user.
 *
 * <p>The selected email address must belong to the authenticated user
 * and must already be verified.</p>
 *
 * <p>The server is responsible for ensuring that only one email
 * address is marked as primary for the account.</p>
 *
 * <p><strong>Why an identifier and not the address itself?</strong> The target
 * is addressed by the record's {@code id}, not by the email string, so that
 * the operation is unambiguous even if the account has multiple verified
 * addresses, and so that the service can enforce ownership with a single
 * {@code findByIdAndUserId} lookup. A mismatched {@code id} (belonging to
 * another user) is reported as a not-found for the caller's account, never as
 * a successful mutation.</p>
 *
 * <p><strong>Server-side rules enforced on this request:</strong></p>
 * <ul>
 *   <li>The email must belong to the authenticated user.</li>
 *   <li>The email must be verified ({@code canBePrimary()}).</li>
 *   <li>If another email is currently primary, it is cleared atomically.</li>
 *   <li>Setting the already-primary email as primary is a no-op (idempotent).</li>
 * </ul>
 *
 * @param emailId identifier of the email address to set as primary
 */
@SuppressWarnings("ALL")
@Schema(description = "Request used to change the primary email address")
public record SetPrimaryEmailRequest(

        @Schema(
                description = "Identifier of the verified email address to set as primary",
                example = "550e8400-e29b-41d4-a716-446655440000",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotNull
        UUID emailId

) {
}