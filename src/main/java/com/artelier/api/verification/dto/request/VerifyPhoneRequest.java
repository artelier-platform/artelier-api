package com.artelier.api.verification.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NonNull;

/**
 * Request used to confirm ownership of a phone number through SMS verification.
 *
 * <p>The verification code must match a valid, unexpired code
 * previously issued for the authenticated user's phone number.</p>
 *
 * <p>Upon successful verification, the server records the verification
 * timestamp in the user's phone verification information.</p>
 *
 * <p><strong>Validation scope.</strong> The DTO only enforces that the code is
 * non-blank, digits-only, and up to 10 characters. It does not enforce a fixed
 * length because the SMS provider's code length is a business configuration
 * that may change; the verification service is responsible for comparing the
 * submitted code against the one actually issued.</p>
 *
 * <p><strong>Code handling.</strong> The code is a short-lived bearer
 * credential: this record overrides {@link #toString()} to redact it, so
 * accidental logging does not leak it.</p>
 *
 * @param code numeric verification code received through SMS
 */
@Schema(description = "Request used to confirm phone number verification")
public record VerifyPhoneRequest(

        @Schema(
                description = "Numeric verification code received through SMS",
                example = "482951",
                maxLength = 10,
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotBlank
        @Pattern(regexp = "^[0-9]+$")
        @Size(max = 10)
        String code

) {
    /**
     * Returns a redacted representation of this request.
     *
     * <p>The verification code must not appear in logs; this override ensures
     * that {@code toString()}-based logging never prints it.</p>
     *
     * @return a string that identifies the request type without exposing the code
     */
    @Override
    public @NonNull String toString() {
        return "VerifyPhoneRequest[code=***]";
    }
}