package com.artelier.api.order.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Thrown when an order item cannot be located by its identifier.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.</p>
 *
 * <p>The missing order item identifier is exposed via Lombok {@code @Getter}
 * ({@link #getOrderItemId()}) for programmatic inspection.</p>
 *
 * @see ArtelierException
 */
@Getter
public class OrderItemNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Identifier of the order item that could not be found.
     */
    private final UUID orderItemId;

    /**
     * Creates an {@code OrderItemNotFoundException} for a missing order item identifier.
     *
     * @param orderItemId the order item identifier that was not found; must not be {@code null}
     * @return a new {@code OrderItemNotFoundException} with HTTP 404
     */
    public static OrderItemNotFoundException byId(UUID orderItemId) {
        return new OrderItemNotFoundException(orderItemId);
    }

    /**
     * Creates a new {@code OrderItemNotFoundException} for a missing order item.
     *
     * @param orderItemId the order item identifier that was not found; must not be {@code null}
     */
    private OrderItemNotFoundException(UUID orderItemId) {
        super("Order item not found: " + orderItemId, HttpStatus.NOT_FOUND, null);
        this.orderItemId = orderItemId;
    }
}