package com.artelier.api.order.exception;

import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Thrown when an order cannot transition to a new status because its current
 * status does not permit the requested transition.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler:
 * the request is well-formed and the caller is authorized, but the resource is
 * in a state that conflicts with the operation.</p>
 *
 * <p>The offending order status is exposed via Lombok {@code @Getter}
 * ({@link #getCurrentStatus()}) for programmatic inspection.</p>
 *
 * @see ArtelierException
 * @see OrderStatus
 */
@Getter
public class InvalidOrderStateException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Current status of the order that caused the state conflict.
     */
    private final OrderStatus currentStatus;

    /**
     * Creates an {@code InvalidOrderStateException} when processing payment for
     * an order in a non-eligible status.
     *
     * @param current the current status of the order that caused the conflict;
     *                must not be {@code null}
     * @return a new {@code InvalidOrderStateException} with HTTP 409
     */
    public static InvalidOrderStateException forPayment(OrderStatus current) {
        return new InvalidOrderStateException(current, null);
    }

    /**
     * Creates an {@code InvalidOrderStateException} when processing payment for
     * an order in a non-eligible status, chaining an underlying cause.
     *
     * @param current the current status of the order that caused the conflict;
     *                must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code InvalidOrderStateException} with HTTP 409
     */
    public static InvalidOrderStateException forPayment(OrderStatus current, Throwable cause) {
        return new InvalidOrderStateException(current, cause);
    }

    /**
     * Creates a new {@code InvalidOrderStateException} for a status conflict on
     * an order.
     *
     * @param current the current status of the order that caused the conflict
     * @param cause   the underlying cause; may be {@code null}
     */
    private InvalidOrderStateException(OrderStatus current, Throwable cause) {
        super(
                "Cannot process payment for order with status: " + current,
                HttpStatus.CONFLICT,
                cause
        );
        this.currentStatus = current;
    }
}