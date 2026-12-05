package com.artelier.api.payment.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Thrown when a payment cannot be located either by its merchant reference or
 * by the order it belongs to.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.</p>
 *
 * <p>Target lookup values are exposed via Lombok {@code @Getter}
 * ({@link #getReference()} and {@link #getOrderId()}) for programmatic
 * inspection.</p>
 *
 * @see ArtelierException
 */
@Getter
public class PaymentNotFoundException extends ArtelierException {

    @Serial private static final long serialVersionUID = 1L;

    /**
     * Merchant reference that did not match any payment, or {@code null} when
     * looking up by order identifier.
     */
    private final String reference;

    /**
     * Order identifier with no associated payment, or {@code null} when
     * looking up by merchant reference.
     */
    private final UUID orderId;

    /**
     * Creates a {@code PaymentNotFoundException} for a lookup by merchant
     * reference.
     *
     * @param reference the reference that did not match any payment; must not
     *                  be {@code null}
     * @return a new {@code PaymentNotFoundException} with HTTP 404
     */
    public static PaymentNotFoundException byReference(String reference) {
        return new PaymentNotFoundException(reference, null, null);
    }

    /**
     * Creates a {@code PaymentNotFoundException} for a lookup by merchant
     * reference, chaining an underlying cause.
     *
     * @param reference the reference that did not match any payment; must not
     *                  be {@code null}
     * @param cause     the underlying cause; may be {@code null}
     * @return a new {@code PaymentNotFoundException} with HTTP 404
     */
    public static PaymentNotFoundException byReference(String reference, Throwable cause) {
        return new PaymentNotFoundException(reference, null, cause);
    }

    /**
     * Creates a {@code PaymentNotFoundException} for a lookup by order
     * identifier.
     *
     * @param orderId the order that has no associated payment; must not be
     *                {@code null}
     * @return a new {@code PaymentNotFoundException} with HTTP 404
     */
    public static PaymentNotFoundException byOrderId(UUID orderId) {
        return new PaymentNotFoundException(null, orderId, null);
    }

    /**
     * Creates a {@code PaymentNotFoundException} for a lookup by order
     * identifier, chaining an underlying cause.
     *
     * @param orderId the order that has no associated payment; must not be
     *                {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code PaymentNotFoundException} with HTTP 404
     */
    public static PaymentNotFoundException byOrderId(UUID orderId, Throwable cause) {
        return new PaymentNotFoundException(null, orderId, cause);
    }

    /**
     * Creates a {@code PaymentNotFoundException} from either a merchant
     * reference or an order identifier and an optional cause.
     *
     * @param reference the missing merchant reference, or {@code null} for
     *                  order-based lookups
     * @param orderId   the order identifier with no payment, or {@code null}
     *                  for reference-based lookups
     * @param cause     the underlying cause; may be {@code null}
     */
    private PaymentNotFoundException(String reference, UUID orderId, Throwable cause) {
        super(buildMessage(reference, orderId), HttpStatus.NOT_FOUND, cause);
        this.reference = reference;
        this.orderId = orderId;
    }

    /**
     * Formats the detail message according to which lookup identifier is set.
     *
     * @param reference the missing merchant reference, if any
     * @param orderId   the order identifier with no payment, if any
     * @return the formatted detail message
     */
    private static String buildMessage(String reference, UUID orderId) {
        if (reference != null) {
            return "Payment not found for reference: " + reference;
        }
        return "No payment found for order: " + orderId;
    }
}