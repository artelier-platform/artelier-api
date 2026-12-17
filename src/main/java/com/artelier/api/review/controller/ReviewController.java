package com.artelier.api.review.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.swagger.SwaggerExamples;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static com.artelier.api.shared.security.PrincipalUtils.requireUserId;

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
    private static final String DESC_CONFLICT =
            "A review already exists for this order item or the purchase is not eligible";
    private final ReviewService reviewService;
    @Operation(
            summary = "Create a product review",
            description = """
                    Creates a review for a purchased order item on behalf of the
                    authenticated user.
                    ## Errors
                    - `400 Bad Request` — invalid payload or missing required fields.
                    - `401 Unauthorized` — missing or invalid Bearer token.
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
                    examples = @ExampleObject(value = SwaggerExamples.REVIEW_CREATED)
            )
    )
    @ApiResponse(responseCode = "404", description = "Order item or user not found")
    @ApiResponse(responseCode = "409", description = DESC_CONFLICT)
    @PostMapping(
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AppResponse<ReviewResponse>> add(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ReviewRequest request
    ) {
        UUID userId = requireUserId(principal);
        ReviewResponse response = reviewService.add(userId, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(AppResponse.success("Review created successfully", response));
    }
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
                    examples = @ExampleObject(value = SwaggerExamples.REVIEW_UPDATED)
            )
    )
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
        UUID userId = requireUserId(principal);
        ReviewResponse response = reviewService.update(userId, reviewId, request);
        return ResponseEntity.ok(AppResponse.success("Review updated successfully", response));
    }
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
                    examples = @ExampleObject(value = SwaggerExamples.REVIEW_DELETED)
            )
    )
    @DeleteMapping(value = "/{reviewId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppResponse<Void>> delete(
            @PathVariable UUID reviewId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        UUID userId = requireUserId(principal);
        reviewService.delete(userId, reviewId);
        return ResponseEntity.ok(AppResponse.success("Review deleted successfully", null));
    }
}