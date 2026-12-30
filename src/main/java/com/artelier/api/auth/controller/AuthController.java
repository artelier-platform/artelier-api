package com.artelier.api.auth.controller;

import com.artelier.api.auth.dto.request.ForgotPasswordRequest;
import com.artelier.api.auth.dto.request.GoogleLoginRequest;
import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RefreshTokenRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.request.ResetPasswordRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.dto.response.PasswordRecoveryResponse;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.swagger.SwaggerExamples;
import com.artelier.api.user.dto.response.UserProfileResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing public authentication, session lifecycle, and password recovery endpoints.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/auth")
@SecurityRequirements
@Tag(
        name = "Authentication",
        description = """
                Account registration and JWT session management. All endpoints are
                **public** — no `Authorization` header.
                ## Session lifecycle
                1. `POST /auth/register` creates the account (`PENDING_VERIFICATION`
                   until the email is verified). A verification email is queued.
                2. `POST /auth/login` returns an access token and a refresh token.
                3. Send the access token as `Authorization: Bearer <token>`.
                4. On expiry, `POST /auth/refresh` with the refresh token. Refresh
                   tokens are **rotated**: each call returns a new pair and the old
                   refresh token stops working.
                5. `POST /auth/logout` revokes the refresh token.
                """
)
public class AuthController {

    private static final String DESC_UNAUTHORIZED =
            "Invalid credentials, or refresh token invalid/expired/already used";
    private static final String DESC_FORBIDDEN =
            "Account is suspended and cannot start a session";

    private final AuthService authService;

    // =========================
    // REGISTRATION & SESSIONS
    // =========================

    /**
     * Registers a new buyer account in {@code PENDING_VERIFICATION} state.
     */
    @Operation(
            operationId = "register",
            summary = "Register an account",
            description = """
                    Creates a new `BUYER` account. The email is **unverified** and the
                    account starts in `PENDING_VERIFICATION`; a verification message
                    is queued. Until verification, only `/user/emails/**`,
                    `/auth/refresh` and `/auth/logout` are usable.
                    Registration does **not** start a session: call `POST /auth/login`
                    afterwards.
                    409 if username, email or phone is already registered.
                    """
    )
    @ApiResponse(
            responseCode = "201",
            description = "Account created successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserProfileResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_REGISTERED)
            )
    )
    @ApiResponse(responseCode = "409", description = "Username, email or phone already registered")
    @PostMapping(
            value = "/register",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<UserProfileResponse>> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        UserProfileResponse userProfileResponse = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("User registered successfully", userProfileResponse));
    }

    /**
     * Authenticates a user with credentials and issues a token pair.
     */
    @Operation(
            operationId = "login",
            summary = "Log in",
            description = """
                    Validates credentials and returns an access token + refresh token.
                    Use the access token as `Authorization: Bearer <token>`.
                    401 on wrong credentials; 403 if the account is suspended.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Login successful",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.AuthResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.AUTH_RESPONSE)
            )
    )
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @PostMapping(
            value = "/login",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request
    ) {
        AuthResponse auth = authService.login(request);
        return ResponseEntity.ok(AppResponse.success("Login successful", auth));
    }

    /**
     * Authenticates a user using a Google ID token and issues a token pair.
     */
    @Operation(
            operationId = "loginWithGoogle",
            summary = "Log in with Google",
            description = """
                    Validates a Google ID token issued to the frontend and returns an
                    access token + refresh token pair. Creates the account on first
                    sign-in if no matching identity or email exists.
                    401 if the ID token is invalid, expired, has a mismatched audience,
                    or the Google email is not verified; 403 if the account is suspended.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Google login successful",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.AuthResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.AUTH_RESPONSE)
            )
    )
    @ApiResponse(
            responseCode = "401",
            description = DESC_UNAUTHORIZED,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.GOOGLE_AUTH_INVALID_TOKEN)
            )
    )
    @ApiResponse(
            responseCode = "403",
            description = DESC_FORBIDDEN,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.FORBIDDEN)
            )
    )
    @PostMapping(
            value = "/google",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<AuthResponse>> loginWithGoogle(
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        AuthResponse auth = authService.loginWithGoogle(request);
        return ResponseEntity.ok(AppResponse.success("Login successful", auth));
    }

    /**
     * Rotates a refresh token to issue a new access and refresh token pair.
     */
    @Operation(
            operationId = "refreshToken",
            summary = "Refresh the session",
            description = """
                    Exchanges a valid refresh token for a new access token and a new
                    refresh token. Refresh tokens are **rotated**: the sent token is
                    invalidated and must be replaced by the new one.
                    401 if the token is invalid, expired or already used.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Token refreshed",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.AuthResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.AUTH_RESPONSE)
            )
    )
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @PostMapping(
            value = "/refresh",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<AuthResponse>> refresh(
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        AuthResponse auth = authService.refresh(request.refreshToken());
        return ResponseEntity.ok(AppResponse.success("Token refreshed", auth));
    }

    /**
     * Revokes the given refresh token to end the refresh session.
     */
    @Operation(
            operationId = "logout",
            summary = "Log out",
            description = """
                    Revokes the given refresh token so it can no longer be used to
                    obtain new access tokens. Access tokens already issued remain
                    valid until they expire.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Logged out successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.LOGGED_OUT)
            )
    )
    @PostMapping(
            value = "/logout",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<Void>> logout(
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        authService.logout(request.refreshToken());
        return ResponseEntity.ok(AppResponse.success("Logged out successfully"));
    }

    // =========================
    // PASSWORD RECOVERY
    // =========================

    /**
     * Initiates a password recovery email without disclosing account existence.
     */
    @Operation(
            operationId = "forgotPassword",
            summary = "Request password recovery",
            description = """
                    Requests a password-reset email for the provided address.

                    The response is intentionally generic and does not reveal
                    whether the email belongs to an existing account.

                    If the account exists, is not suspended and has a verified
                    email address, a password-reset token is generated and
                    the recovery email is sent.

                    Previously issued pending password-reset tokens are invalidated.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Password recovery request processed",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.PasswordRecoveryResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PASSWORD_RECOVERY_REQUESTED)
            )
    )
    @PostMapping(
            value = "/forgot-password",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<PasswordRecoveryResponse>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request
    ) {
        PasswordRecoveryResponse response = authService.forgotPassword(request);

        return ResponseEntity.ok(
                AppResponse.success("Password recovery request processed", response)
        );
    }

    /**
     * Consumes a password-reset token, updates the password, and revokes active sessions.
     */
    @Operation(
            operationId = "resetPassword",
            summary = "Reset account password",
            description = """
                    Resets the account password using a valid password-reset token.

                    The token must be valid, unexpired and unused.
                    Once successfully consumed, it cannot be reused.

                    All pending password-reset tokens are invalidated and
                    all active user sessions are revoked after the password
                    is successfully changed.

                    401 if the token is invalid, expired or already used.
                    403 if the account is suspended.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Password changed successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.PasswordRecoveryResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PASSWORD_RESET_SUCCESSFUL)
            )
    )
    @ApiResponse(
            responseCode = "401",
            description = "Password-reset token is invalid, expired or already used",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.UNAUTHORIZED)
            )
    )
    @ApiResponse(
            responseCode = "403",
            description = DESC_FORBIDDEN,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.FORBIDDEN)
            )
    )
    @PostMapping(
            value = "/reset-password",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<PasswordRecoveryResponse>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request
    ) {
        PasswordRecoveryResponse response = authService.resetPassword(request);

        return ResponseEntity.ok(
                AppResponse.success("Password changed successfully", response)
        );
    }
}