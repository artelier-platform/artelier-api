package com.artelier.api.review.service.impl;

import com.artelier.api.order.repository.OrderItemRepository;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.mapper.ReviewMapper;
import com.artelier.api.review.repository.ReviewRepository;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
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
        throw new UnsupportedOperationException("TODO");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ReviewResponse update(UUID userId, UUID reviewId, ReviewRequest request) {
        throw new UnsupportedOperationException("TODO");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void delete(UUID userId, UUID reviewId) {
        throw new UnsupportedOperationException("TODO");
    }
}