package com.artelier.api.review.service;

import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Service contract for managing product reviews.
 *
 * <p>Enforces purchase eligibility, ownership checks, and the one-review-per-order-item
 * rule across review creation, modification, and removal.</p>
 */
public interface ReviewService {

    /**
     * Creates a new review for a purchased order item on behalf of the specified user.
     *
     * @param ignoredUserId  identifier of the authenticated user creating the review
     * @param ignoredRequest payload containing the order item ID, rating (1 to 5), and optional comment
     * @return the persisted {@link ReviewResponse}
     */
    ReviewResponse add(UUID ignoredUserId, ReviewRequest ignoredRequest);

    /**
     * Updates an existing review owned by the specified user.
     *
     * @param ignoredUserId   identifier of the authenticated user requesting the update
     * @param ignoredReviewId identifier of the review to update
     * @param ignoredRequest  updated review rating and optional comment
     * @return the updated {@link ReviewResponse}
     */
    ReviewResponse update(UUID ignoredUserId, UUID ignoredReviewId, ReviewRequest ignoredRequest);

    /**
     * Deletes an existing review owned by the specified user.
     *
     * @param ignoredUserId   identifier of the authenticated user requesting deletion
     * @param ignoredReviewId identifier of the review to delete
     */
    void delete(UUID ignoredUserId, UUID ignoredReviewId);

    /**
     * Retrieves a paginated list of reviews for the specified product.
     *
     * @param productId identifier of the product whose reviews are requested
     * @param pageable  pagination and sorting information
     * @return a {@link Page} of {@link ReviewResponse} entries for the product
     */
    Page<ReviewResponse> getProductReviews(UUID productId, Pageable pageable);

    /**
     * Retrieves aggregated review metrics (such as average rating and total count)
     * for the specified product.
     *
     * @param productId identifier of the product to summarize
     * @return the {@link ReviewSummaryResponse} containing the product's review summary
     */
    ReviewSummaryResponse getProductSummary(UUID productId);
}