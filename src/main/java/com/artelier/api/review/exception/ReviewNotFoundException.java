package com.artelier.api.review.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Thrown when a review cannot be located by its identifier.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.</p>
 *
 * <p>The missing review identifier is exposed via Lombok {@code @Getter}
 * ({@link #getReviewId()}) for programmatic inspection.</p>
 *
 * @see ArtelierException
 */
@Getter
public class ReviewNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Identifier of the review that could not be found.
     */
    private final UUID reviewId;

    /**
     * Creates a {@code ReviewNotFoundException} for a missing review identifier.
     *
     * @param reviewId the review identifier that was not found; must not be {@code null}
     * @return a new {@code ReviewNotFoundException} with HTTP 404
     */
    public static ReviewNotFoundException byId(UUID reviewId) {
        return new ReviewNotFoundException(reviewId);
    }

    /**
     * Creates a new {@code ReviewNotFoundException} for a missing review.
     *
     * @param reviewId the review identifier that was not found; must not be {@code null}
     */
    private ReviewNotFoundException(UUID reviewId) {
        super("Review not found: " + reviewId, HttpStatus.NOT_FOUND, null);
        this.reviewId = reviewId;
    }
}