package com.artelier.api.review.mapper;

import com.artelier.api.review.dto.projection.ReviewSummaryProjection;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.review.entity.Review;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct mapper for converting between review DTOs and the review entity.
 *
 * <p>Flattens associated author and product identifiers into {@link ReviewResponse}
 * so callers receive a read-ready projection without extra queries.</p>
 */
@SuppressWarnings("unused")
@Mapper(componentModel = "spring")
public interface ReviewMapper {

    /**
     * Converts a review entity into a {@link ReviewResponse} DTO.
     *
     * @param review source review entity
     * @return mapped {@link ReviewResponse}
     */
    @Mapping(target = "userId", source = "user.id")
    @Mapping(target = "username", source = "user.username")
    @Mapping(target = "productId", source = "product.id")
    ReviewResponse toResponse(Review review);

    /**
     * Creates a new review entity from a creation request.
     *
     * @param request validated review request payload
     * @return new review entity before associating user, order item, and product
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "user", ignore = true)
    @Mapping(target = "product", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Review toEntity(ReviewRequest request);

    /**
     * Converts a repository summary projection into a {@link ReviewSummaryResponse},
     * normalizing missing aggregates to zero values.
     *
     * @param projection aggregated summary projection from the repository
     * @return mapped {@link ReviewSummaryResponse}
     */
    default ReviewSummaryResponse toSummaryResponse(ReviewSummaryProjection projection) {
        if (projection == null) {
            return new ReviewSummaryResponse(0.0, 0L);
        }
        double average = projection.getAverageRating() != null
                ? projection.getAverageRating()
                : 0.0;
        long total = projection.getTotalReviews() != null
                ? projection.getTotalReviews()
                : 0L;
        return new ReviewSummaryResponse(average, total);
    }
}