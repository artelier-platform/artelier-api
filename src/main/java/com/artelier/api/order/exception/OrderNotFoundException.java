package com.artelier.api.order.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Thrown when an order cannot be located by its identifier.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.</p>
 *
 * <p>The missing order identifier is exposed via Lombok {@code @Getter}
 * ({@link #getOrderId()}) for programmatic inspection.</p>
 *
 * @see ArtelierException
 */
@Getter
public class OrderNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Identifier of the order that could not be found.
     */
    private final UUID orderId;

    /**
     * Creates an {@code OrderNotFoundException} for a missing order identifier.
     *
     * @param orderId the order identifier that was not found; must not be {@code null}
     * @return a new {@code OrderNotFoundException} with HTTP 404
     */
    public static OrderNotFoundException byId(UUID orderId) {
        return new OrderNotFoundException(orderId, null);
    }

    /**
     * Creates an {@code OrderNotFoundException} for a missing order identifier,
     * chaining an underlying cause.
     *
     * @param orderId the order identifier that was not found; must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code OrderNotFoundException} with HTTP 404
     */
    public static OrderNotFoundException byId(UUID orderId, Throwable cause) {
        return new OrderNotFoundException(orderId, cause);
    }

    /**
     * Creates a new {@code OrderNotFoundException} for a missing order.
     *
     * @param orderId the order identifier that was not found; must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     */
    private OrderNotFoundException(UUID orderId, Throwable cause) {
        super("Order not found: " + orderId, HttpStatus.NOT_FOUND, cause);
        this.orderId = orderId;
    }
}