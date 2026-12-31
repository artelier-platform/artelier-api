package com.artelier.api.review.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Thrown when a review is created for an order item that has already been reviewed.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler. It is
 * thrown both by the pre-insert existence check and by the
 * {@code DataIntegrityViolationException} fallback that guards against concurrent
 * creations (the database enforces one review per order item).</p>
 *
 * @see ArtelierException
 */
@Getter
public class ReviewAlreadyExistsException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Identifier of the order item that already has a review.
     */
    private final UUID orderItemId;

    /**
     * Creates a {@code ReviewAlreadyExistsException} for the given order item.
     *
     * @param orderItemId the already-reviewed order item; must not be {@code null}
     * @return a new {@code ReviewAlreadyExistsException} with HTTP 409
     */
    public static ReviewAlreadyExistsException forOrderItem(UUID orderItemId) {
        return new ReviewAlreadyExistsException(orderItemId, null);
    }

    /**
     * Creates a {@code ReviewAlreadyExistsException} preserving the underlying failure.
     *
     * @param orderItemId the already-reviewed order item; must not be {@code null}
     * @param cause       the persistence error that revealed the duplicate
     * @return a new {@code ReviewAlreadyExistsException} with HTTP 409
     */
    public static ReviewAlreadyExistsException forOrderItem(UUID orderItemId, Throwable cause) {
        return new ReviewAlreadyExistsException(orderItemId, cause);
    }

    /**
     * Creates a new {@code ReviewAlreadyExistsException}.
     *
     * @param orderItemId the already-reviewed order item
     * @param cause       the underlying cause; may be {@code null}
     */
    private ReviewAlreadyExistsException(UUID orderItemId, Throwable cause) {
        super("A review already exists for order item " + orderItemId, HttpStatus.CONFLICT, cause);
        this.orderItemId = orderItemId;
    }
}
