package com.artelier.api.verification.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NonNull;

/**
 * Request used to verify ownership of an email address.
 *
 * <p>The verification token is issued by the server and delivered
 * to the email address being verified.</p>
 *
 * <p>The server validates the token, checks its expiration and
 * associates the verification with the corresponding email record.</p>
 *
 * <p><strong>Token handling.</strong> The token is a bearer credential. This
 * record overrides {@link #toString()} to redact it, so accidental logging
 * (including via Lombok-generated debug output or framework exception
 * messages) does not leak the value. Callers should apply the same discipline
 * to any other logging they perform with this object.</p>
 *
 * <p><strong>Validation scope.</strong> The only syntactic checks performed at
 * the boundary are non-blank and a generous maximum length (2048 chars, enough
 * for any reasonable JWT). Cryptographic validation — signature, expiry,
 * issuer, subject format — is performed by the verification service, not by the
 * DTO.</p>
 *
 * @param token valid email verification token
 */

@SuppressWarnings("unused")
@Schema(description = "Request used to verify an email address")
public record VerifyEmailRequest(

        @Schema(
                description = "Email verification token received by email",
                example = "eyJhbGciOiJIUzI1NiJ9.emailVerificationToken",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotBlank
        @Size(max = 2048)
        String token

) {

    /**
     * Returns a redacted representation of this request.
     *
     * <p>The token is a bearer credential and must not appear in logs. This
     * override ensures that even {@code toString()}-based logging (including
     * default debug output from frameworks) never prints the raw token.</p>
     *
     * @return a string that identifies the request type without exposing the
     *         token
     */
    @Override
    public @NonNull String toString() {
        return "VerifyEmailRequest[token=***]";
    }
}