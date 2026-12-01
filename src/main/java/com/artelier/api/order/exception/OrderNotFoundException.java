package com.artelier.api.order.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Thrown when an order cannot be located by its identifier.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.</p>
 */
public class OrderNotFoundException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception for a missing order.
     *
     * @param orderId the order identifier that was not found; must not be {@code null}
     */
    public OrderNotFoundException(UUID orderId) {
        super("Order not found: " + orderId, HttpStatus.NOT_FOUND);
    }
}