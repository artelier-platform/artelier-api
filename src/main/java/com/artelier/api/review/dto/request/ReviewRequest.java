package com.artelier.api.review.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request used to create a review for a purchased product.
 *
 * <p>The order item identifies the product being reviewed.
 * The authenticated user is automatically associated with the review
 * by the server.</p>
 *
 * <p>The rating must be between 1 and 5.
 * The comment is optional and cannot exceed 2000 characters.</p>
 *
 * <p>The server must verify that the order item belongs to the
 * authenticated user, that the purchase satisfies the review
 * eligibility requirements, and that the item has not already
 * been reviewed.</p>
 *
 * <p><strong>Why the client sends {@code orderItemId} and not
 * {@code productId}.</strong> A review is tied to a concrete purchase, not to a
 * product in the abstract. Sending the order item lets the server verify
 * eligibility (ownership, order status) with a single lookup, and makes the
 * "one review per purchased item" rule enforceable. The product is derived from
 * the order item server-side, so the client cannot review a product it did not
 * buy.</p>
 *
 * <p><strong>Comment is optional.</strong> A rating without a comment is a valid
 * review. The {@code @Size(max = 2000)} constraint applies only when the field
 * is present; a {@code null} comment passes validation.</p>
 *
 * @param orderItemId identifier of the purchased order item; must not be
 *                    {@code null}
 * @param rating      product rating (1 to 5); must not be {@code null}
 * @param comment     optional review comment (maximum 2000 characters); may be
 *                    {@code null}
 */
@SuppressWarnings("unused")
@Schema(description = "Request used to create a product review")
public record ReviewRequest(

        @Schema(
                description = "Identifier of the purchased order item being reviewed",
                example = "550e8400-e29b-41d4-a716-446655440000",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotNull
        UUID orderItemId,

        @Schema(
                description = "Product rating from 1 to 5",
                example = "5",
                minimum = "1",
                maximum = "5",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotNull
        @Min(1)
        @Max(5)
        Integer rating,

        @Schema(
                description = "Optional review comment",
                example = "Excellent product and great quality.",
                maxLength = 2000
        )
        @Size(max = 2000)
        String comment

) { }