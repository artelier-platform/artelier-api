package com.artelier.api.order.exception;

import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Thrown when an order cannot transition to a new status because its current
 * status does not permit the requested transition.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler:
 * the request is well-formed and the caller is authorized, but the resource is
 * in a state that conflicts with the operation.</p>
 */
public class InvalidOrderStateException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception for a status conflict on an order.
     *
     * @param current the current status of the order that caused the conflict
     */
    public InvalidOrderStateException(OrderStatus current) {
        super(
                "Cannot process payment for order with status: " + current,
                HttpStatus.CONFLICT,
                null
        );
    }
}