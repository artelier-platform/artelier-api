package com.artelier.api.review.exception;

import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Thrown when a review is attempted for an order item whose order is not in
 * {@link OrderStatus#SHIPPED}.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler: the
 * request is well-formed and the caller owns the item, but the order is in a state
 * that does not allow reviewing yet (or anymore, e.g. cancelled).</p>
 *
 * @see ArtelierException
 * @see OrderStatus
 */
@Getter
public class OrderItemNotReviewableException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Identifier of the order item that cannot be reviewed.
     */
    private final UUID orderItemId;

    /**
     * Current status of the order that owns the item.
     */
    private final OrderStatus currentStatus;

    /**
     * Creates an {@code OrderItemNotReviewableException} for an item whose order is
     * not shipped.
     *
     * @param orderItemId   the order item that cannot be reviewed; must not be {@code null}
     * @param currentStatus the current status of the owning order; must not be {@code null}
     * @return a new {@code OrderItemNotReviewableException} with HTTP 409
     */
    public static OrderItemNotReviewableException forStatus(UUID orderItemId, OrderStatus currentStatus) {
        return new OrderItemNotReviewableException(orderItemId, currentStatus);
    }

    /**
     * Creates a new {@code OrderItemNotReviewableException}.
     *
     * @param orderItemId   the order item that cannot be reviewed
     * @param currentStatus the current status of the owning order
     */
    private OrderItemNotReviewableException(UUID orderItemId, OrderStatus currentStatus) {
        super(
                "Only items from SHIPPED orders can be reviewed, current status: " + currentStatus,
                HttpStatus.CONFLICT,
                null
        );
        this.orderItemId = orderItemId;
        this.currentStatus = currentStatus;
    }
}