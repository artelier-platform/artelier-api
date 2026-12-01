package com.artelier.api.payment.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Thrown when a payment cannot be located either by its merchant reference or
 * by the order it belongs to.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.</p>
 */
public class PaymentNotFoundException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception for a lookup by merchant reference.
     *
     * @param reference the reference that did not match any payment
     */
    public PaymentNotFoundException(String reference) {
        super("Payment not found for reference: " + reference, HttpStatus.NOT_FOUND, null);
    }

    /**
     * Creates the exception for a lookup by order identifier.
     *
     * @param orderId the order that has no associated payment
     */
    public PaymentNotFoundException(UUID orderId) {
        super("No payment found for order: " + orderId, HttpStatus.NOT_FOUND, null);
    }
}