package com.artelier.api.user.controller;
import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.security.PrincipalUtils;
import com.artelier.api.shared.swagger.SwaggerExamples;
import com.artelier.api.user.dto.request.AddUserEmailRequest;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.service.UserEmailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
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

import java.util.List;
import java.util.UUID;
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
@Tag(
        name = "User Emails",
        description = """
                Manage the email addresses of the authenticated user's account.
                ## Rules
                - Max **3** emails per account.
                - New emails start **unverified** and **non-primary**.
                - Only verified emails can become primary.
                - The primary email cannot be removed.
                - The last remaining email cannot be removed.
                """
)
@SecurityRequirement(name = "bearerAuth")
public class UserEmailController {
    private final UserEmailService userEmailService;
    @Operation(
            summary = "Add an email address",
            description = """
                    Adds a new email to the authenticated user's account. The email is
                    normalized (trimmed, lower-cased), created **unverified** and
                    **non-primary**, and a verification message with a one-time token
                    is sent to it.
                    Emails are **globally unique** across all users, verified or not.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Email added successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserEmailResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_EMAIL_ADDED)))
    @ApiResponse(responseCode = "409", description = "Email already registered or max emails reached")
    @PostMapping(value = "/emails",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<UserEmailResponse>> addEmail(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AddUserEmailRequest request
    ) {
        UUID userId = PrincipalUtils.requireUserId(principal);
        UserEmailResponse response = userEmailService.addEmail(userId, request.email());
        return ResponseEntity.ok(AppResponse.success("Email added successfully", response));
    }
    @Operation(
            summary = "Verify an email address",
            description = """
                    **Public** — the user may not have a session when following the link.
                    Validates the token (signature, expiry, subject format), marks the
                    email verified and promotes it to primary if the account had none.
                    Idempotent: re-clicking returns the current state without error.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Email verified successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserEmailResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_EMAIL_VERIFIED)))
    @ApiResponse(responseCode = "400", description = "Verification token invalid or expired")
    @ApiResponse(responseCode = "404", description = "Email record not found")
    @SecurityRequirements
    @GetMapping(value = "/emails/verify", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<UserEmailResponse>> verifyEmail(
            @RequestParam String token
    ) {
        UserEmailResponse response = userEmailService.verifyEmail(token);
        return ResponseEntity.ok(AppResponse.success("Email verified successfully", response));
    }
    @Operation(
            summary = "Resend verification email",
            description = """
                    Issues a **fresh** verification token and queues a new email for an
                    **unverified** address owned by the authenticated user.
                    Ownership is enforced by `emailId` + authenticated user; a mismatch
                    returns `404`. Resending for an already-verified address is a no-op
                    (`200`). Rate limited per address (default 60s) → `429`.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Verification email queued",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserEmailResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_EMAIL_RESEND_QUEUED)))
    @ApiResponse(responseCode = "429", description = "Too many requests — wait before retrying")
    @PostMapping(value = "/emails/{emailId}/resend", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<UserEmailResponse>> resend(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID emailId
    ) {
        UUID userId = PrincipalUtils.requireUserId(principal);
        UserEmailResponse response = userEmailService.resendVerificationEmail(userId, emailId);
        return ResponseEntity.ok(AppResponse.success("Verification email queued", response));
    }
    @Operation(
            summary = "Set primary email",
            description = """
                    Promotes a **verified** email of the authenticated user to primary.
                    The previously primary email is demoted. Calling with the
                    already-primary email is a no-op (`200`). Unverified target → `400`.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Primary email updated successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserEmailResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_EMAIL_PRIMARY_UPDATED)))
    @PutMapping(value = "/emails/{emailId}/primary", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<UserEmailResponse>> setPrimary(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID emailId
    ) {
        UUID userId = PrincipalUtils.requireUserId(principal);
        UserEmailResponse response = userEmailService.setPrimary(userId, emailId);
        return ResponseEntity.ok(AppResponse.success("Primary email updated successfully", response));
    }
    @Operation(
            summary = "Remove an email address",
            description = """
                    Removes a **secondary** email from the authenticated user's account.
                    The primary email and the last remaining email cannot be removed
                    (`400`). To remove the primary, first promote another verified email
                    via `PUT /user/emails/{emailId}/primary`.
                    """
    )
    @ApiResponse(responseCode = "204", description = "Email removed successfully")
    @DeleteMapping("/emails/{emailId}")
    public ResponseEntity<Void> removeEmail(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID emailId
    ) {
        UUID userId = PrincipalUtils.requireUserId(principal);
        userEmailService.removeEmail(userId, emailId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/emails", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get authenticated user's emails",
            description = "Returns all email addresses associated with the currently authenticated user."
    )
    @ApiResponse(
            responseCode = "200",
            description = "User emails retrieved successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(
                            schema = @Schema(implementation = UserEmailResponse.class)
                    )
            )
    )
    public ResponseEntity<AppResponse<List<UserEmailResponse>>> getCurrentUserEmails(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "User emails retrieved successfully",
                userEmailService.listEmails(principal.getUser().getId())
        ));
    }
}