package com.artelier.api.review.service.impl;

import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.OrderItemNotFoundException;
import com.artelier.api.order.repository.OrderItemRepository;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.entity.Review;
import com.artelier.api.review.exception.OrderItemNotReviewableException;
import com.artelier.api.review.exception.ReviewAlreadyExistsException;
import com.artelier.api.review.exception.ReviewNotFoundException;
import com.artelier.api.review.mapper.ReviewMapper;
import com.artelier.api.review.repository.ReviewRepository;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Default {@link ReviewService} implementation for managing product reviews.
 *
 * <p>Coordinates review persistence, order-item purchase verification,
 * user lookup, and DTO mapping.</p>
 */
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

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

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ReviewResponse add(UUID userId, ReviewRequest request) {
        User user = findActiveUser(userId);

        OrderItem orderItem = orderItemRepository.findById(request.orderItemId())
                .orElseThrow(() -> OrderItemNotFoundException.byId(request.orderItemId()));

        // Ownership goes first so nothing about another user's purchase is leaked.
        if (!orderItem.getOrder().getUser().getId().equals(userId)) {
            throw ArtelierException.forbidden("You can only review your own purchases");
        }

        OrderStatus status = orderItem.getOrder().getStatus();
        if (status != OrderStatus.SHIPPED) {
            throw OrderItemNotReviewableException.forStatus(orderItem.getId(), status);
        }

        if (reviewRepository.existsByOrderItemId(orderItem.getId())) {
            throw ReviewAlreadyExistsException.forOrderItem(orderItem.getId());
        }

        Review review = reviewMapper.toEntity(request);
        review.setUser(user);
        review.setOrderItem(orderItem);
        review.setProduct(orderItem.getProduct());

        try {
            // Flush now so a concurrent duplicate fails here and not at commit time.
            return reviewMapper.toResponse(reviewRepository.saveAndFlush(review));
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
        Review review = findOwnReview(userId, reviewId);

        review.setRating(request.rating());
        review.setComment(request.comment());

        // Flush before mapping so the response carries the refreshed update timestamp.
        reviewRepository.flush();
        return reviewMapper.toResponse(review);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void delete(UUID userId, UUID reviewId) {
        findActiveUser(userId);
        reviewRepository.delete(findOwnReview(userId, reviewId));
    }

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

    private Review findOwnReview(UUID userId, UUID reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> ReviewNotFoundException.byId(reviewId));

        if (!review.getUser().getId().equals(userId)) {
            throw ArtelierException.forbidden("Access denied to this review");
        }
        return review;
    }
}
