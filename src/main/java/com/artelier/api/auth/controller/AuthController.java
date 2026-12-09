package com.artelier.api.auth.controller;

import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RefreshTokenRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.user.dto.response.UserProfileResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing account registration and the JWT session lifecycle.
 *
 * <p>Every endpoint is <b>public</b>: callers do not have a valid access token
 * yet (register, login) or are precisely trying to obtain or revoke one
 * (refresh, logout). They are explicitly excluded from the global
 * {@code bearerAuth} requirement through {@link SecurityRequirements}, so
 * Swagger UI does not send an {@code Authorization} header for them.</p>
 *
 * <p>This class only handles HTTP concerns. Credential checks, token issuing
 * and refresh-token rotation live in {@link AuthService}.</p>
 *
 * @see AuthService
 */
@AllArgsConstructor
@RestController
@RequestMapping("/auth")
@Tag(
        name = "Authentication",
        description = """
        Account registration and JWT session management.

        ## Access

        All endpoints in this group are **public**. No `Authorization` header
        must be sent.

        ## Session lifecycle

        1. `POST /auth/register` creates the account. A verification email is
           queued for the address provided.
        2. `POST /auth/login` returns an access token and a refresh token.
        3. Send the access token as `Authorization: Bearer <token>` on protected
           endpoints.
        4. When the access token expires, call `POST /auth/refresh` with the
           refresh token. Refresh tokens are **rotated**: each refresh returns
           a new pair and the previous refresh token stops working.
        5. `POST /auth/logout` revokes the refresh token.
        """
)
public class AuthController {

    // =========================================================
    // OpenAPI shared descriptions
    // =========================================================

    private static final String DESC_BAD_REQUEST =
            "The request contains invalid data or violates a validation constraint";
    private static final String DESC_UNAUTHORIZED =
            "Invalid credentials, or the refresh token is invalid, expired or already used";
    private static final String DESC_FORBIDDEN =
            "The account is suspended and cannot start a session";
    private static final String DESC_SERVER_ERROR =
            "Unexpected server error";

    // =========================================================
    // Dependencies
    // =========================================================

    private final AuthService authService;

    // =========================================================
    // REGISTER
    // =========================================================

    /**
     * Registers a new buyer account.
     *
     * @param request registration payload
     * @return {@code 201 Created} with the created {@link UserProfileResponse}
     */
    @Operation(
            operationId = "register",
            summary = "Register an account",
            description = """
                    Creates a new account with the `BUYER` role.

                    The email is created as **unverified**, the account starts in
                    `PENDING_VERIFICATION` and a verification message is queued
                    for it. Until the email is verified, the account can only
                    use `/user/emails/**`, `/auth/refresh` and `/auth/logout`.

                    Registration does not start a session: call
                    `POST /auth/login` afterwards.

                    ## Errors

                    - `400 Bad Request` — invalid payload (missing fields, weak
                      password, malformed email or phone).
                    - `409 Conflict` — the username, email or phone is already
                      registered.
                    """
    )
    @ApiResponse(
            responseCode = "201",
            description = "Account created successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "registered",
                            value = """
                                    {
                                      "success": true,
                                      "message": "User registered successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "username": "Geronimo01",
                                        "firstName": "Geronimo",
                                        "lastName": "Rodriguez",
                                        "phoneCountryCode": "+57",
                                        "phoneNumber": "3001234567",
                                        "phoneVerifiedAt": null,
                                        "profileImageUrl": null,
                                        "status": "PENDING_VERIFICATION",
                                        "role": "BUYER",
                                        "emails": [],
                                        "createdAt": "2026-11-05T18:00:00Z"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "400",
            description = DESC_BAD_REQUEST,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "409",
            description = "The username, email or phone number is already registered",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @SecurityRequirements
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

    // =========================================================
    // LOGIN
    // =========================================================

    /**
     * Authenticates a user and issues a token pair.
     *
     * @param request login credentials
     * @return {@code 200 OK} with the {@link AuthResponse}
     */
    @Operation(
            operationId = "login",
            summary = "Log in",
            description = """
                    Validates the credentials and returns an access token and a
                    refresh token.

                    Use the access token as `Authorization: Bearer <token>` on
                    protected endpoints.

                    ## Errors

                    - `400 Bad Request` — missing or malformed fields.
                    - `401 Unauthorized` — wrong credentials.
                    - `403 Forbidden` — the account is suspended.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Login successful",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(responseCode = "400", description = DESC_BAD_REQUEST)
    @ApiResponse(
            responseCode = "401",
            description = DESC_UNAUTHORIZED,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @SecurityRequirements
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

    // =========================================================
    // REFRESH
    // =========================================================

    /**
     * Exchanges a valid refresh token for a new token pair.
     *
     * @param request body holding the refresh token
     * @return {@code 200 OK} with a new {@link AuthResponse}
     */
    @Operation(
            operationId = "refreshToken",
            summary = "Refresh the session",
            description = """
                    Exchanges a valid refresh token for a new access token and a
                    new refresh token.

                    Refresh tokens are **rotated**: the token sent in this
                    request is invalidated and must be replaced by the new one
                    in the response.

                    ## Errors

                    - `400 Bad Request` — `refreshToken` is missing or blank.
                    - `401 Unauthorized` — the token is invalid, expired or was
                      already used.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Token refreshed",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(responseCode = "400", description = DESC_BAD_REQUEST)
    @ApiResponse(
            responseCode = "401",
            description = DESC_UNAUTHORIZED,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @SecurityRequirements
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

    // =========================================================
    // LOGOUT
    // =========================================================

    /**
     * Revokes the given refresh token.
     *
     * @param request body holding the refresh token to revoke
     * @return {@code 200 OK} confirming the logout
     */
    @Operation(
            operationId = "logout",
            summary = "Log out",
            description = """
                    Revokes the given refresh token so it can no longer be used
                    to obtain new access tokens.

                    Access tokens already issued remain valid until they expire.

                    ## Errors

                    - `400 Bad Request` — `refreshToken` is missing or blank.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Logged out successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "logged-out",
                            value = """
                                    {
                                      "success": true,
                                      "message": "Logged out successfully",
                                      "data": null
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "400", description = DESC_BAD_REQUEST)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @SecurityRequirements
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
}