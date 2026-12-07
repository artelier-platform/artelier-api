package com.artelier.api.review.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.dto.AppResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST controller exposing operations to create, update, and delete product reviews.
 *
 * <p>All endpoints require an authenticated {@link UserPrincipal} and pass the
 * caller's user ID to {@link ReviewService}, which enforces purchase eligibility,
 * review ownership, and the one-review-per-order-item rule.</p>
 *
 * @see ReviewService
 * @see ReviewRequest
 * @see ReviewResponse
 */
@RestController
@RequestMapping("/reviews")
@RequiredArgsConstructor
@Tag(
        name = "Reviews",
        description = """
                Endpoints for creating, updating, and deleting product reviews.

                ## Access

                All endpoints require a valid Bearer JWT. Only the authenticated
                account owner can create, update, or delete their own reviews;
                another user or an admin cannot act on behalf of a different user.

                ## Business rules

                - A review is tied to a purchased order item (`orderItemId`).
                - Rating must be between `1` and `5`; `comment` is optional
                  (up to `2000` characters).
                """
)
@SecurityRequirement(name = "bearerAuth")
public class ReviewController {

    private static final String DESC_UNAUTHORIZED =
            "Authentication required: the Bearer token is missing, expired or invalid";

    private static final String DESC_BAD_REQUEST =
            "The request contains invalid data or violates a validation constraint";

    private static final String DESC_FORBIDDEN =
            "The authenticated user is not allowed to perform this operation";

    private static final String DESC_NOT_FOUND =
            "The requested resource does not exist";

    private static final String DESC_CONFLICT =
            "A review already exists for this order item or the purchase is not eligible";

    private static final String DESC_SERVER_ERROR =
            "Unexpected server error";

    private final ReviewService reviewService;

    /**
     * Creates a new product review for the authenticated user.
     *
     * @param principal authenticated user principal
     * @param request   review creation payload
     * @return {@code 201 Created} with the created {@link ReviewResponse}
     */
    @Operation(
            summary = "Create a product review",
            description = """
                    Creates a review for a purchased order item on behalf of the
                    authenticated user.

                    ## Errors

                    - `400 Bad Request` — invalid payload or missing required fields.
                    - `401 Bad Request / 401 Unauthorized` — missing or invalid Bearer token.
                    - `404 Not Found` — order item or user not found.
                    - `409 Conflict` — review already exists or order item is ineligible.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "201",
            description = "Review created successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Review created successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "userId": "550e8400-e29b-41d4-a716-446655440001",
                                        "username": "Geronimo01",
                                        "productId": "550e8400-e29b-41d4-a716-446655440002",
                                        "rating": 5,
                                        "comment": "Excellent product and great quality.",
                                        "createdAt": "2026-12-05T18:00:00Z",
                                        "updatedAt": "2026-12-05T18:00:00Z"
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
    @ApiResponse(responseCode = "409", description = DESC_CONFLICT)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    @PostMapping(
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<ReviewResponse>> add(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ReviewRequest request
    ) {
        UUID userId = requireAuthenticatedUserId(principal);
        ReviewResponse response = reviewService.add(userId, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(AppResponse.success("Review created successfully", response));
    }

    /**
     * Updates an existing review owned by the authenticated user.
     *
     * @param reviewId  identifier of the review to update
     * @param principal authenticated user principal
     * @param request   updated review payload
     * @return {@code 200 OK} with the updated {@link ReviewResponse}
     */
    @Operation(
            summary = "Update a product review",
            description = """
                    Updates the rating and optional comment of an existing review
                    owned by the authenticated user.

                    ## Errors

                    - `400 Bad Request` — invalid `reviewId` UUID or invalid payload.
                    - `401 Unauthorized` — missing or invalid Bearer token.
                    - `403 Forbidden` — review belongs to another user.
                    - `404 Not Found` — review not found.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "Review updated successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Review updated successfully",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "userId": "550e8400-e29b-41d4-a716-446655440001",
                                        "username": "Geronimo01",
                                        "productId": "550e8400-e29b-41d4-a716-446655440002",
                                        "rating": 4,
                                        "comment": "Updated comment after a week of use.",
                                        "createdAt": "2026-12-05T18:00:00Z",
                                        "updatedAt": "2026-12-05T19:00:00Z"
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
    @PutMapping(
            value = "/{reviewId}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<ReviewResponse>> update(
            @PathVariable UUID reviewId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ReviewRequest request
    ) {
        UUID userId = requireAuthenticatedUserId(principal);
        ReviewResponse response = reviewService.update(userId, reviewId, request);
        return ResponseEntity.ok(AppResponse.success("Review updated successfully", response));
    }

    /**
     * Deletes an existing review owned by the authenticated user.
     *
     * @param reviewId  identifier of the review to delete
     * @param principal authenticated user principal
     * @return {@code 200 OK} confirming deletion
     */
    @Operation(
            summary = "Delete a product review",
            description = """
                    Deletes an existing review owned by the authenticated user.

                    ## Errors

                    - `400 Bad Request` — invalid `reviewId` UUID.
                    - `401 Unauthorized` — missing or invalid Bearer token.
                    - `403 Forbidden` — review belongs to another user.
                    - `404 Not Found` — review not found.
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponse(
            responseCode = "200",
            description = "Review deleted successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            value = """
                                    {
                                      "success": true,
                                      "message": "Review deleted successfully",
                                      "data": null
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
    @DeleteMapping(value = "/{reviewId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<Void>> delete(
            @PathVariable UUID reviewId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        UUID userId = requireAuthenticatedUserId(principal);
        reviewService.delete(userId, reviewId);
        return ResponseEntity.ok(AppResponse.success("Review deleted successfully", null));
    }

    private static UUID requireAuthenticatedUserId(UserPrincipal principal) {
        if (principal == null || principal.getUser() == null) {
            throw new AccessDeniedException("Authentication is required");
        }
        return principal.getUser().getId();
    }
}