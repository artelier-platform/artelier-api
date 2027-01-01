package com.artelier.api.review.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
        name = "ReviewSummaryResponse",
        description = "Aggregated rating information for a product"
)
public record ReviewSummaryResponse(

        @Schema(
                description = "Average product rating",
                example = "4.5",
                nullable = true
        )
        Double averageRating,

        @Schema(
                description = "Total number of reviews",
                example = "12"
        )
        long reviewCount

) {
}