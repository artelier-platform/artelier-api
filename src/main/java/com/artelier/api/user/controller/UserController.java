package com.artelier.api.user.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;
import java.util.UUID;

/**
 * REST controller exposing user profile retrieval and update.
 *
 * <p>Profile reads and updates are addressed by {@code userId} in the path. This
 * is intentional for now (administrative and self-service access share the same
 * shape), but implementations should enforce that the authenticated caller is
 * allowed to act on the given {@code userId} — otherwise the endpoint becomes an
 * IDOR. If the intent is strictly "self-service", consider switching to a
 * {@code /me/profile} route that derives the user from the security context.</p>
 *
 * <p>Fields that cannot be changed through this controller (username, emails,
 * phone, status, role) are documented at the DTO level
 * ({@link UpdateUserProfileRequest}).</p>
 *
 * @see UserService
 * @see UpdateUserProfileRequest
 * @see UserProfileResponse
 */
@RestController
@RequestMapping("/users")
@Tag(
        name = "User Profiles",
        description = """
        Endpoints for retrieving and updating user profile information.

        ## Access

        All endpoints require a valid Bearer JWT.

        ## Editable fields

        Only `firstName`, `lastName` and `profileImageUrl` can be modified
        through these endpoints. Username, email addresses, phone number,
        account status and role are managed elsewhere.

        ## Partial updates

        `PUT /users/{userId}/profile` treats `null` (or absent) fields as
        "leave unchanged"; it is not possible to clear a field through this
        endpoint.
        """
)
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private static final String DESC_UNAUTHORIZED =
            "Authentication required: the Bearer token is missing, expired or invalid";

    private static final String DESC_BAD_REQUEST =
            "The request contains invalid data";

    private static final String DESC_FORBIDDEN =
            "The authenticated user is not allowed to perform this operation";

    private static final String DESC_NOT_FOUND =
            "The requested user does not exist";

    private static final String DESC_SERVER_ERROR =
            "Unexpected server error";

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /**
     * Returns the profile of the user identified by {@code userId}.
     *
     * @param userId the user identifier, as a UUID string
     * @return {@code 200 OK} with the user's {@link UserProfileResponse}
     */
    @Operation(
            summary = "Get a user profile",
            description = """
                    Returns the profile of the user identified by `userId`.

                    The response never includes credentials, tokens, or other
                    sensitive material.

                    ## Errors

                    - `400 Bad Request` — `userId` is not a valid UUID.
                    - `404 Not Found` — no user exists with the given identifier.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "User profile retrieved successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "User profile retrieved successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "username": "Geronimo01",
                                        "firstName": "Geronimo",
                                        "lastName": "Rodriguez",
                                        "phoneCountryCode": "+57",
                                        "phoneNumber": "3001234567",
                                        "phoneVerifiedAt": "2026-11-05T18:30:00Z",
                                        "profileImageUrl": "https://res.cloudinary.com/example/image/upload/profile.jpg",
                                        "status": "ACTIVE",
                                        "role": "BUYER",
                                        "emails": [],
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
    @ApiResponse(responseCode = "404", description = DESC_NOT_FOUND)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @GetMapping(value = "/{userId}/profile", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<UserProfileResponse>> getProfile(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (!isOwner(principal, userId) && !isAdmin(principal)) {
            throw new AccessDeniedException("Not allowed to read this profile");
        }
        return ResponseEntity.ok(AppResponse.success(
                "User profile retrieved successfully", userService.getProfile(userId)));
    }

    /**
     * Applies a partial update to the profile of the user identified by
     * {@code userId} and returns the resulting profile.
     *
     * <p>Only the fields present in {@code request} are applied; absent fields
     * are left unchanged. Field-level constraints are validated by the DTO.</p>
     *
     * @param userId  the user identifier, as a UUID string
     * @param request the partial update payload
     * @return {@code 200 OK} with the updated {@link UserProfileResponse}
     */
    @Operation(
            summary = "Update a user profile",
            description = """
                    Applies a partial update to the profile of the user identified
                    by `userId` and returns the resulting profile.

                    Only the fields present in the request are applied; absent
                    (or `null`) fields are left unchanged. It is **not** possible
                    to clear a field through this endpoint.

                    ## Editable fields

                    - `firstName` (1–58 characters, non-blank)
                    - `lastName` (1–34 characters, non-blank)
                    - `profileImageUrl` (max 500 characters)

                    Username, emails, phone number, status and role are **not**
                    modifiable here.

                    ## Errors

                    - `400 Bad Request` — the payload is invalid (blank name,
                      oversized field, etc.).
                    - `404 Not Found` — no user exists with the given identifier.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "User profile updated successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "User profile updated successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "username": "Geronimo01",
                                        "firstName": "Geronimo",
                                        "lastName": "Rodriguez",
                                        "phoneCountryCode": "+57",
                                        "phoneNumber": "3001234567",
                                        "phoneVerifiedAt": "2026-11-05T18:30:00Z",
                                        "profileImageUrl": "https://res.cloudinary.com/example/image/upload/profile.jpg",
                                        "status": "ACTIVE",
                                        "role": "BUYER",
                                        "emails": [],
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
    @ApiResponse(responseCode = "404", description = DESC_NOT_FOUND)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @PutMapping(value = "/{userId}/profile",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<UserProfileResponse>> updateProfile(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateUserProfileRequest request
    ) {
        if (!isOwner(principal, userId)) {   // un ADMIN tampoco puede editar datos ajenos
            throw new AccessDeniedException("Not allowed to update this profile");
        }
        return ResponseEntity.ok(AppResponse.success(
                "User profile updated successfully", userService.updateProfile(userId, request)));
    }

    private static boolean isOwner(UserPrincipal p, UUID userId) {
        return p != null && userId.equals(p.getUser().getId());
    }

    private static boolean isAdmin(UserPrincipal p) {
        return p != null && p.getAuthorities().stream()
                .anyMatch(a -> Objects.equals(a.getAuthority(), "ROLE_ADMIN"));
    }
}