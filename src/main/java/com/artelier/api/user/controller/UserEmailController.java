package com.artelier.api.user.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.user.dto.request.AddUserEmailRequest;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.service.UserEmailService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * REST controller exposing email-address management for the authenticated user.
 *
 * <p>All endpoints operate on the <em>authenticated</em> user's account, derived
 * from {@link UserPrincipal}. The caller never supplies the {@code userId}: this
 * is deliberate and prevents IDOR issues where a client could manipulate another
 * user's emails by guessing identifiers.</p>
 *
 * <p>Business rules enforced by {@link UserEmailService} (and documented at the
 * OpenAPI level in the class-level {@code @Tag}): at most three emails per
 * account, new emails start unverified, only verified emails may become primary,
 * the primary email cannot be removed, and the last remaining email cannot be
 * removed.</p>
 *
 * <p>The verification endpoint is intentionally public: the user follows a link
 * from their inbox and may not yet have a session. All other endpoints require a
 * Bearer JWT.</p>
 *
 * @see UserEmailService
 * @see com.artelier.api.user.dto.request.AddUserEmailRequest
 * @see com.artelier.api.user.dto.response.UserEmailResponse
 */
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
@Tag(
        name = "User Emails",
        description = """
        Endpoints for managing the email addresses associated with the
        authenticated user's account.

        ## Access

        Email management endpoints require a valid Bearer JWT unless
        explicitly documented as public.

        ## Email rules

        - A user can have a maximum of **3 email addresses**.
        - Every newly added email starts as **unverified**.
        - An email must be verified before it can become the primary email.
        - The primary email cannot be removed.
        - The last remaining email cannot be removed.
        """
)
@SecurityRequirement(name = "bearerAuth")
public class UserEmailController {

    private static final String DESC_UNAUTHORIZED =
            "Authentication required: the Bearer token is missing, expired or invalid";

    private static final String DESC_BAD_REQUEST =
            "The request contains invalid data or the email cannot be used for this operation";

    private static final String DESC_CONFLICT =
            "The email is already registered or the user has reached the maximum number of emails";

    private static final String DESC_NOT_FOUND =
            "The requested email address does not exist";

    private static final String DESC_FORBIDDEN =
            "The authenticated user is not allowed to perform this operation";

    private static final String DESC_SERVER_ERROR =
            "Unexpected server error";

    private final UserEmailService userEmailService;

    // =========================================================
    // ADD EMAIL
    // =========================================================

    /**
     * Adds a new email address to the authenticated user's account.
     *
     * <p>The email is normalized server-side (trimmed, lower-cased), created as
     * unverified and non-primary, and a verification message is sent to the
     * address. The response reflects the persisted record, not the request.</p>
     *
     * @param principal the authenticated user; injected by Spring Security
     * @param request   the email to add; validated at the boundary
     * @return {@code 200 OK} with the created {@link UserEmailResponse}
     */
    @Operation(
            summary = "Add an email address",
            description = """
                    Adds a new email address to the authenticated user's account.

                    The email is normalized (trimmed and lower-cased) and created
                    as **unverified** and **non-primary**. A verification message
                    containing a one-time token is sent to the provided address.

                    ## Limits and conflicts

                    - A user can have a maximum of **3 email addresses**.
                    - Email addresses are **globally unique** across all users,
                      whether or not they are verified.

                    ## Errors

                    - `409 Conflict` — the address is already registered, or the
                      user already holds the maximum number of emails.
                    - `400 Bad Request` — the payload is syntactically invalid.
                    - `403 Forbidden` — the account is suspended.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "Email address added successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Email added successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "email": "secondary@example.com",
                                        "isPrimary": false,
                                        "isVerified": false,
                                        "verifiedAt": null,
                                        "createdAt": "2026-11-05T18:00:00Z"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "400", description = DESC_BAD_REQUEST)
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(responseCode = "409", description = DESC_CONFLICT)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @PostMapping(
            value = "/emails",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<UserEmailResponse>> addEmail(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AddUserEmailRequest request
    ) {

        UUID userId = principal.getUser().getId();

        UserEmailResponse response =
                userEmailService.addEmail(userId, request.email());

        return ResponseEntity.ok(
                AppResponse.success(
                        "Email added successfully",
                        response
                )
        );
    }

    // =========================================================
    // VERIFY EMAIL
    // =========================================================

    /**
     * Verifies an email address using a token received by email.
     *
     * <p>This endpoint is <strong>public</strong>: the user follows a link from
     * their inbox and may not have an authenticated session yet. The token is a
     * bearer credential and is never echoed back in the response or in logs.</p>
     *
     * <p>The operation is idempotent: verifying an already-verified address
     * returns the current state without side effects.</p>
     *
     * @param token the verification token; required query parameter
     * @return {@code 200 OK} with the verified {@link UserEmailResponse}
     */
    @Operation(
            summary = "Verify an email address",
            description = """
                    Verifies ownership of an email address using the token
                    received by email.

                    This endpoint is **public** because the user may not yet have
                    an authenticated session when following the verification link.

                    ## Behavior

                    - The token is validated for signature, expiry and subject format.
                    - On success the email is marked verified and, if the account
                      had no primary email yet, promoted to primary.
                    - Verification is **idempotent**: re-clicking the link returns
                      the current state without error.

                    ## Errors

                    - `400 Bad Request` — the token is malformed, tampered, or expired.
                    - `404 Not Found` — the token is valid but the email record no
                      longer exists (e.g. deleted after the token was issued).
                    """,
            security = {}
    )
    @ApiResponse(
            responseCode = "200",
            description = "Email address verified successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Email verified successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "email": "secondary@example.com",
                                        "isPrimary": true,
                                        "isVerified": true,
                                        "verifiedAt": "2026-11-05T18:30:00Z",
                                        "createdAt": "2026-11-05T18:00:00Z"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "400", description = "The verification token is invalid or expired")
    @ApiResponse(responseCode = "404", description = DESC_NOT_FOUND)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @SecurityRequirements
    @GetMapping(
            value = "/emails/verify",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<UserEmailResponse>> verifyEmail(
            @Parameter(
                    description = "One-time verification token received by email",
                    required = true,
                    example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI1NTBlODQwMC0..."
            )
            @RequestParam String token
    ) {

        UserEmailResponse response =
                userEmailService.verifyEmail(token);

        return ResponseEntity.ok(
                AppResponse.success(
                        "Email verified successfully",
                        response
                )
        );
    }

    // =========================================================
    // RESEND VERIFICATION EMAIL
    // =========================================================

    /**
     * Resends the verification email for an unverified address owned by the
     * authenticated user.
     *
     * <p>Ownership is enforced by resolving the target through
     * {@code emailId} together with the authenticated {@code userId}; a
     * mismatched pair is reported as {@code 404} rather than succeeding, so the
     * caller cannot probe for other users' email identifiers.</p>
     *
     * <p>Only <strong>unverified</strong> addresses can be re-verified. Calling
     * this endpoint on an already-verified address is a no-op that returns
     * {@code 200} with the current state, mirroring the idempotency of
     * {@link #verifyEmail(String)}.</p>
     *
     * <p>Each call issues a <strong>fresh</strong> token (claim
     * {@code purpose=email_verify}) whose lifetime is independent of the
     * access-token lifetime, so expired or lost links can be recovered by
     * simply requesting a new one. A per-address rate limit
     * ({@link UserEmailService#RESEND_MIN_INTERVAL}) protects the mail provider
     * and the recipient from abuse; violating it yields {@code 429}.</p>
     *
     * @param principal the authenticated user; injected by Spring Security
     * @param emailId   the identifier of the unverified email to re-verify
     * @return {@code 200 OK} with the email record (still unverified) and a
     *         {@code Retry-After} hint derived from the rate-limit window
     */
    @Operation(
            summary = "Resend verification email",
            description = """
                    Issues a new verification token and queues a new verification
                    email for an **unverified** address owned by the authenticated
                    user.

                    ## Behavior

                    - Ownership is enforced by `emailId` + authenticated `userId`;
                      a mismatch returns `404`, never a successful resend.
                    - Only unverified addresses can be re-verified. Resending for
                      an already-verified address is a no-op (`200`).
                    - A **fresh** token is issued on every call, with
                      `purpose=email_verify` and an expiry independent of the
                      access token, so expired links can be recovered.
                    - Rate limited per address to one request every
                      `UserEmailService.RESEND_MIN_INTERVAL` (default 60s).

                    ## Errors

                    - `404 Not Found` — no email with that `emailId` belongs to
                      the authenticated user.
                    - `429 Too Many Requests` — a verification email was requested
                      too recently; see the `Retry-After` header.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "Verification email queued",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Verification email queued",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "email": "secondary@example.com",
                                        "isPrimary": false,
                                        "isVerified": false,
                                        "verifiedAt": null,
                                        "createdAt": "2026-11-05T18:00:00Z"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "404", description = DESC_NOT_FOUND)
    @ApiResponse(responseCode = "429", description = "Too many requests: wait before requesting another verification email")
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @PostMapping(
            value = "/emails/{emailId}/resend",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<UserEmailResponse>> resend(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(
                    description = "Identifier of the unverified email to re-verify",
                    required = true,
                    example = "550e8400-e29b-41d4-a716-446655440000"
            )
            @PathVariable UUID emailId
    ) {

        UUID userId = principal.getUser().getId();

        UserEmailResponse response =
                userEmailService.resendVerificationEmail(userId, emailId);

        return ResponseEntity.ok(
                AppResponse.success(
                        "Verification email queued",
                        response
                )
        );
    }

    // =========================================================
    // SET PRIMARY EMAIL
    // =========================================================

    /**
     * Promotes an existing, verified email of the authenticated user to primary.
     *
     * <p>Ownership is enforced by addressing the target through
     * {@code emailId} together with the authenticated {@code userId}; a
     * mismatched pair is reported as {@code 404} rather than succeeding.</p>
     *
     * <p>Idempotent if the target is already primary.</p>
     *
     * @param principal the authenticated user; injected by Spring Security
     * @param emailId   the identifier of the email to promote
     * @return {@code 200 OK} with the email now marked primary
     */
    @Operation(
            summary = "Set primary email",
            description = """
                    Changes the primary email address of the authenticated user.

                    The selected email must:
                    - belong to the authenticated user;
                    - already be verified.

                    The previously primary email is automatically demoted, so the
                    account always has **at most one** primary email.

                    Calling this endpoint with the already-primary email is a no-op
                    and returns the current state.

                    ## Errors

                    - `400 Bad Request` — the target email is not verified.
                    - `404 Not Found` — no email with that `emailId` belongs to the
                      authenticated user.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "Primary email updated successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Primary email updated successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "email": "secondary@example.com",
                                        "isPrimary": true,
                                        "isVerified": true,
                                        "verifiedAt": "2026-11-05T18:30:00Z",
                                        "createdAt": "2026-11-05T18:00:00Z"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "400", description = DESC_BAD_REQUEST)
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "404", description = DESC_NOT_FOUND)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @PutMapping(
            value = "/emails/{emailId}/primary",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<UserEmailResponse>> setPrimary(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(
                    description = "Identifier of the verified email to promote",
                    required = true,
                    example = "550e8400-e29b-41d4-a716-446655440000"
            )
            @PathVariable UUID emailId
    ) {

        UUID userId = principal.getUser().getId();

        UserEmailResponse response =
                userEmailService.setPrimary(userId, emailId);

        return ResponseEntity.ok(
                AppResponse.success(
                        "Primary email updated successfully",
                        response
                )
        );
    }

    // =========================================================
    // REMOVE EMAIL
    // =========================================================

    /**
     * Removes a secondary email from the authenticated user's account.
     *
     * <p>The primary email and the last remaining email cannot be removed; both
     * cases are reported as {@code 400 Bad Request} with a policy-violation
     * reason. Removing an email that belongs to another user is reported as
     * {@code 404}, never as a successful removal.</p>
     *
     * @param principal the authenticated user; injected by Spring Security
     * @param emailId   the identifier of the email to remove
     * @return {@code 204 No Content} on success
     */
    @Operation(
            summary = "Remove an email address",
            description = """
                    Removes a secondary email address from the authenticated
                    user's account.

                    The primary email cannot be removed, and the last remaining
                    email cannot be removed. To remove the primary email, first
                    promote another verified email via
                    `PUT /user/emails/{emailId}/primary`.

                    ## Errors

                    - `400 Bad Request` — the target is the primary email or the
                      last remaining email.
                    - `404 Not Found` — no email with that `emailId` belongs to
                      the authenticated user.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "204",
            description = "Email address removed successfully"
    )
    @ApiResponse(responseCode = "400", description = DESC_BAD_REQUEST)
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "404", description = DESC_NOT_FOUND)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @DeleteMapping("/emails/{emailId}")
    public ResponseEntity<Void> removeEmail(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(
                    description = "Identifier of the email to remove",
                    required = true,
                    example = "550e8400-e29b-41d4-a716-446655440000"
            )
            @PathVariable UUID emailId
    ) {

        UUID userId = principal.getUser().getId();

        userEmailService.removeEmail(userId, emailId);

        return ResponseEntity.noContent().build();
    }
}