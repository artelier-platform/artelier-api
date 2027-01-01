package com.artelier.api.review.service.impl;

import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.OrderItemNotFoundException;
import com.artelier.api.order.repository.OrderItemRepository;
import com.artelier.api.review.dto.projection.ReviewSummaryProjection;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.review.entity.Review;
import com.artelier.api.review.exception.OrderItemNotReviewableException;
import com.artelier.api.review.exception.ReviewAlreadyExistsException;
import com.artelier.api.review.exception.ReviewNotFoundException;
import com.artelier.api.review.mapper.ReviewMapper;
import com.artelier.api.review.repository.ReviewRepository;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.util.Arguments;
import com.artelier.api.shared.web.PageUtils;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

import static com.artelier.api.shared.web.PageUtils.sanitize;

/**
 * Default {@link ReviewService} implementation for managing product reviews.
 *
 * <p>Coordinates review persistence, order-item purchase eligibility, ownership
 * verification, user status checks, pagination sanitization, and DTO mapping.</p>
 */
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    /**
     * Pagination and sorting policy for product review queries, allowing sorting
     * by {@code rating} or {@code createdAt} (defaulting to the newest first) up to
     * 100 items per page.
     */
    private static final PageUtils.PagePolicy REVIEW_PAGE_POLICY = new PageUtils.PagePolicy(
            Set.of("rating", "createdAt"),
            Sort.by(Sort.Direction.DESC, "createdAt"),
            100
    );

    /**
     * Repository for persisting and querying product reviews.
     */
    private final ReviewRepository reviewRepository;

    /**
     * Repository used to verify that the reviewed order item exists and is eligible.
     */
    private final OrderItemRepository orderItemRepository;

    /**
     * Repository used to resolve the authenticated review author.
     */
    private final UserRepository userRepository;

    /**
     * Mapper converting review entities to {@link ReviewResponse} DTOs.
     */
    private final ReviewMapper reviewMapper;

    // ─── Commands ─────────────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ReviewResponse add(UUID userId, ReviewRequest request) {
        User reviewer = findActiveUser(userId);
        OrderItem orderItem = findReviewableOrderItem(userId, request.orderItemId());

        ensureNoExistingReview(orderItem.getId());

        Review review = reviewMapper.toEntity(request);
        review.setUser(reviewer);
        review.setOrderItem(orderItem);
        review.setProduct(orderItem.getProduct());

        try {
            // Flush eagerly so a concurrent duplicate fails here rather than at commit time.
            Review savedReview = reviewRepository.saveAndFlush(review);
            return reviewMapper.toResponse(savedReview);
        } catch (DataIntegrityViolationException ex) {
            throw ReviewAlreadyExistsException.forOrderItem(orderItem.getId(), ex);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ReviewResponse update(UUID userId, UUID reviewId, ReviewRequest request) {
        findActiveUser(userId);
        Review existingReview = findOwnReview(userId, reviewId);

        existingReview.setRating(request.rating());
        existingReview.setComment(request.comment());

        // Flush before mapping so the response carries the refreshed update timestamp.
        reviewRepository.flush();
        return reviewMapper.toResponse(existingReview);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void delete(UUID userId, UUID reviewId) {
        findActiveUser(userId);
        Review existingReview = findOwnReview(userId, reviewId);
        reviewRepository.delete(existingReview);
    }

    // ─── Queries ──────────────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public Page<ReviewResponse> getProductReviews(UUID productId, Pageable pageable) {
        Arguments.requireNonNull(productId, "productId");
        Arguments.requireNonNull(pageable, "pageable");

        Pageable sanitizedPageable = sanitize(pageable, REVIEW_PAGE_POLICY);
        Page<Review> reviewPage = reviewRepository.findByProductId(productId, sanitizedPageable);

        return reviewPage.map(reviewMapper::toResponse);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ReviewSummaryResponse getProductSummary(UUID productId) {
        Arguments.requireNonNull(productId, "productId");

        ReviewSummaryProjection projection = reviewRepository.getProductSummary(productId);
        return reviewMapper.toSummaryResponse(projection);
    }

    // ─── Validation & Lookup Helpers ──────────────────────────────────────────

    /**
     * Loads the user and verifies they are eligible to create or manage reviews.
     *
     * @param userId identifier of the authenticated user
     * @return the verified active {@link User}
     * @throws UserNotFoundException  if no user exists with {@code userId}
     * @throws UserSuspendedException if the user account is suspended
     * @throws ArtelierException      if the user account is not active
     */
    private User findActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw UserSuspendedException.of(userId);
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ArtelierException.forbidden("Only active accounts can review products");
        }
        return user;
    }

    /**
     * Loads an order item and verifies ownership and shipment eligibility for reviewing.
     *
     * @param userId      identifier of the user attempting to review
     * @param orderItemId identifier of the purchased order item
     * @return the eligible {@link OrderItem}
     * @throws OrderItemNotFoundException     if the order item does not exist
     * @throws ArtelierException              if the order item belongs to another user
     * @throws OrderItemNotReviewableException if the order has not been shipped
     */
    private OrderItem findReviewableOrderItem(UUID userId, UUID orderItemId) {
        OrderItem orderItem = orderItemRepository.findById(orderItemId)
                .orElseThrow(() -> OrderItemNotFoundException.byId(orderItemId));

        // Ownership goes first so nothing about another user's purchase is leaked.
        UUID ownerId = orderItem.getOrder().getUser().getId();
        if (!ownerId.equals(userId)) {
            throw ArtelierException.forbidden("You can only review your own purchases");
        }

        OrderStatus orderStatus = orderItem.getOrder().getStatus();
        if (orderStatus != OrderStatus.SHIPPED) {
            throw OrderItemNotReviewableException.forStatus(orderItem.getId(), orderStatus);
        }
        return orderItem;
    }

    /**
     * Ensures no review has already been submitted for the given order item.
     *
     * @param orderItemId identifier of the order item to check
     * @throws ReviewAlreadyExistsException if a review already exists for {@code orderItemId}
     */
    private void ensureNoExistingReview(UUID orderItemId) {
        if (reviewRepository.existsByOrderItemId(orderItemId)) {
            throw ReviewAlreadyExistsException.forOrderItem(orderItemId);
        }
    }

    /**
     * Loads a review and verifies that it belongs to the specified user.
     *
     * @param userId   identifier of the authenticated user
     * @param reviewId identifier of the review
     * @return the owned {@link Review}
     * @throws ReviewNotFoundException if no review exists with {@code reviewId}
     * @throws ArtelierException       if the review belongs to another user
     */
    private Review findOwnReview(UUID userId, UUID reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> ReviewNotFoundException.byId(reviewId));

        if (!review.getUser().getId().equals(userId)) {
            throw ArtelierException.forbidden("Access denied to this review");
        }
        return review;
    }
}