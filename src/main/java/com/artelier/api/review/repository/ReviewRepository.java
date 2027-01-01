package com.artelier.api.review.repository;

import com.artelier.api.review.dto.projection.ReviewSummaryProjection;
import com.artelier.api.review.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

/**
 * Spring Data JPA repository for managing {@link Review} entities.
 * Provides existence checks and cleanup operations scoped by order item.
 */
@SuppressWarnings("unused")
public interface ReviewRepository extends JpaRepository<Review, UUID> {

    /**
     * Checks whether a review already exists for the specified order item.
     *
     * @param orderItemId unique identifier of the order item
     * @return {@code true} if a review exists for {@code orderItemId}; {@code false} otherwise
     */
    boolean existsByOrderItemId(UUID orderItemId);

    /**
     * Deletes any review associated with the specified order item.
     *
     * @param orderItemId unique identifier of the order item whose review should be removed
     */
    void deleteByOrderItemId(UUID orderItemId);

    /**
     * Retrieves aggregated rating summary metrics for the specified product.
     *
     * @param productId identifier of the product whose review summary is requested
     * @return a {@link ReviewSummaryProjection} containing average rating and count
     */
    @Query("""
            SELECT AVG(r.rating) AS averageRating,
                   COUNT(r.id) AS totalReviews
            FROM Review r
            WHERE r.product.id = :productId
            """)
    ReviewSummaryProjection getProductSummary(@Param("productId") UUID productId);


    /**
     * Retrieves a paginated list of reviews associated with the specified product.
     *
     * @param productId identifier of the product whose reviews are requested
     * @param pageable  pagination and sorting parameters
     * @return a {@link Page} of {@link Review} entities matching the product
     */
    @Query("""
            SELECT r
            FROM Review r
            WHERE r.product.id = :productId
            """)
    Page<Review> findByProductId(@Param("productId") UUID productId, Pageable pageable);
}