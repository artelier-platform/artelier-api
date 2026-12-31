package com.artelier.api.user.controller;
import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.security.PrincipalUtils;
import com.artelier.api.shared.swagger.SwaggerExamples;
import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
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
import java.util.UUID;
@RestController
@RequestMapping("/users")
@Tag(
        name = "User Profiles",
        description = """
                Retrieve and update user profiles. All endpoints require a Bearer JWT.
                Only `firstName`, `lastName` and `profileImageUrl` are editable;
                absent fields are left unchanged. Username, emails, phone, status
                and role are managed elsewhere.
                """
)
@SecurityRequirement(name = "bearerAuth")
public class UserController {
    private final UserService userService;
    public UserController(UserService userService) {
        this.userService = userService;
    }
    @GetMapping(value = "/{userId}/profile", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get a user profile",
            description = "Returns the profile of `userId`. Caller must be the owner or an admin."
    )
    @ApiResponse(responseCode = "200", description = "Profile retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserProfileResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_PROFILE)))
    public ResponseEntity<AppResponse<UserProfileResponse>> getProfile(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (!PrincipalUtils.isOwner(principal, userId) && !PrincipalUtils.isAdmin(principal)) {
            throw new AccessDeniedException("Not allowed to read this profile");
        }
        return ResponseEntity.ok(AppResponse.success(
                "User profile retrieved successfully", userService.getProfile(userId)));
    }
    @PutMapping(value = "/{userId}/profile",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Update a user profile",
            description = "Partial update of `userId`. Only the owner may update; null fields are left unchanged."
    )
    @ApiResponse(responseCode = "200", description = "Profile updated",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserProfileResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_PROFILE)))
    public ResponseEntity<AppResponse<UserProfileResponse>> updateProfile(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateUserProfileRequest request
    ) {
        if (!PrincipalUtils.isOwner(principal, userId)) {
            throw new AccessDeniedException("Not allowed to update this profile");
        }
        return ResponseEntity.ok(AppResponse.success(
                "User profile updated successfully", userService.updateProfile(userId, request)));
    }

    @GetMapping(value = "/me", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get authenticated user's profile",
            description = "Returns the profile of the currently authenticated user."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Authenticated user's profile retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(
                            implementation = SwaggerResponses.UserProfileResponseBody.class
                    ),
                    examples = @ExampleObject(value = SwaggerExamples.USER_PROFILE)
            )
    )
    public ResponseEntity<AppResponse<UserProfileResponse>> getCurrentUser(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "User profile retrieved successfully",
                userService.getProfile(principal.getUser().getId())
        ));
    }
}