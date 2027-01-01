package com.artelier.api.review.dto.projection;

import com.artelier.api.review.repository.ReviewRepository;

import java.util.UUID;

/**
 * Closed projection for product review summary aggregations returned by
 * {@link ReviewRepository#getProductSummary(UUID)}.
 *
 * <p>Uses interface-based getters so Spring Data JPA can bind aggregate aliases
 * ({@code averageRating} and {@code totalReviews}) without coupling the
 * repository layer to API response DTO constructors.</p>
 */
public interface ReviewSummaryProjection {

    /**
     * Average rating for the requested product, or {@code null} when no
     * matching reviews exist.
     *
     * @return average rating value, or {@code null} if empty
     */
    Double getAverageRating();

    /**
     * Total number of reviews counted for the requested product.
     *
     * @return review count
     */
    Long getTotalReviews();
}