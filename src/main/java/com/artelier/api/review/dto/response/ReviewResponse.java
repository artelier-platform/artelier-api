package com.artelier.api.review.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/**
 * Response containing a product review.
 *
 * <p>Includes the review identifier, author information, product identifier,
 * rating, optional comment, and creation and modification timestamps.</p>
 *
 * <p>The author and product information are derived from their
 * corresponding entities rather than supplied by the client.</p>
 *
 * <p><strong>Read-only projection.</strong> Produced by the review mapper from a
 * {@code Review} entity and never accepted as request input. Mutations go through
 * {@link com.artelier.api.review.dto.request.ReviewRequest}.</p>
 *
 * <p><strong>Nullability.</strong> {@code comment} is {@code null} when the user
 * left a rating without text. All other fields are non-{@code null} for a
 * persisted review.</p>
 *
 * <p><strong>Author denormalization.</strong> {@code userId} and {@code username}
 * are flattened from the associated {@code User} so that the client does not need
 * a second call to render the review. This is a deliberate denormalization for
 * read convenience; the underlying relation is many-to-one and the author cannot
 * change after creation.</p>
 *
 * @param id         unique review identifier; never {@code null}
 * @param userId     identifier of the user who created the review; never
 *                   {@code null}
 * @param username   username of the review author (denormalized for display);
 *                   never {@code null}
 * @param productId  identifier of the reviewed product; never {@code null}
 * @param rating     product rating (between 1 and 5)
 * @param comment    optional review comment; may be {@code null}
 * @param createdAt  timestamp when the review was created; never {@code null}
 * @param updatedAt  timestamp when the review was last modified; never
 *                   {@code null}
 */
@SuppressWarnings("unused")
@Schema(
        name = "ReviewResponse",
        description = "Product review information"
)
public record ReviewResponse(

        @Schema(example = "550e8400-e29b-41d4-a716-446655440000")
        UUID id,

        @Schema(example = "550e8400-e29b-41d4-a716-446655440001")
        UUID userId,

        @Schema(example = "Geronimo01")
        String username,

        @Schema(example = "550e8400-e29b-41d4-a716-446655440002")
        UUID productId,

        @Schema(
                description = "Product rating",
                example = "5",
                minimum = "1",
                maximum = "5"
        )
        int rating,

        @Schema(
                description = "Optional review comment",
                example = "Excellent product and great quality.",
                maxLength = 2000
        )
        String comment,

        @Schema(example = "2026-11-05T18:00:00Z")
        Instant createdAt,

        @Schema(example = "2026-11-05T19:00:00Z")
        Instant updatedAt

) {
}