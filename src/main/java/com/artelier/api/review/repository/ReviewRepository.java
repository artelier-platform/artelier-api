package com.artelier.api.review.repository;

import com.artelier.api.review.entity.Review;
import org.springframework.data.jpa.repository.JpaRepository;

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
}