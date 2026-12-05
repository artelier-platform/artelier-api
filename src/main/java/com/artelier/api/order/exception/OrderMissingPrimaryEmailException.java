package com.artelier.api.order.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a payment cannot be initiated because the user who owns
 * the order has no primary email address on file.
 *
 * <p>Maps to HTTP 422. The request is syntactically valid and the caller is
 * authorized to pay for the order, but the server cannot fulfill the operation
 * due to the current state of the user's account. Wompi requires a
 * {@code customer_email} on every transaction, so the absence of a primary email
 * is a hard precondition for the payment flow.</p>
 *
 * <p>Semantically this is <strong>not</strong> a client input error ({@code 400}),
 * nor a missing resource ({@code 404}), nor a conflict with an existing resource
 * ({@code 409}). It is an unprocessable state: the user must complete email
 * verification or set a primary email before retrying. {@code 422} communicates
 * exactly that to API consumers.</p>
 *
 * <p>This exception is intentionally distinct from
 * {@code UserEmailNotFoundException} (which lives in the {@code user} domain and
 * represents a lookup failure) because here the failure is a precondition check
 * on the payment flow, not a missing-resource lookup.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.User#getPrimaryEmail()
 */
@Getter
public class OrderMissingPrimaryEmailException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * The identifier of the order whose owner lacks a primary email.
     */
    private final UUID orderId;

    /**
     * The identifier of the user that owns the order, when available.
     * May be {@code null} if the caller did not resolve it.
     */
    private final UUID userId;

    /**
     * Creates an {@code OrderMissingPrimaryEmailException} for the specified order.
     *
     * @param orderId the order that cannot be paid; must not be {@code null}
     * @return a new {@code OrderMissingPrimaryEmailException} with HTTP 422
     */
    public static OrderMissingPrimaryEmailException forOrder(UUID orderId) {
        return new OrderMissingPrimaryEmailException(orderId, null, null);
    }

    /**
     * Creates an {@code OrderMissingPrimaryEmailException} for the specified order,
     * chaining an underlying cause.
     *
     * @param orderId the order that cannot be paid; must not be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code OrderMissingPrimaryEmailException} with HTTP 422
     */
    public static OrderMissingPrimaryEmailException forOrder(UUID orderId, Throwable cause) {
        return new OrderMissingPrimaryEmailException(orderId, null, cause);
    }

    /**
     * Creates an {@code OrderMissingPrimaryEmailException} for the specified order
     * and user.
     *
     * @param orderId the order that cannot be paid; must not be {@code null}
     * @param userId  the owner of the order; may be {@code null}
     * @return a new {@code OrderMissingPrimaryEmailException} with HTTP 422
     */
    public static OrderMissingPrimaryEmailException forOrderAndUser(UUID orderId, UUID userId) {
        return new OrderMissingPrimaryEmailException(orderId, userId, null);
    }

    /**
     * Creates an {@code OrderMissingPrimaryEmailException} for the specified order
     * and user, chaining an underlying cause.
     *
     * @param orderId the order that cannot be paid; must not be {@code null}
     * @param userId  the owner of the order; may be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code OrderMissingPrimaryEmailException} with HTTP 422
     */
    public static OrderMissingPrimaryEmailException forOrderAndUser(UUID orderId, UUID userId, Throwable cause) {
        return new OrderMissingPrimaryEmailException(orderId, userId, cause);
    }

    /**
     * Creates a new {@code OrderMissingPrimaryEmailException} for the specified
     * order and optional user and cause.
     *
     * <p>The generated message follows the pattern
     * {@code "User has no primary email for payment on order <orderId>"},
     * preserving the wording already used by the existing payment flow.</p>
     *
     * @param orderId the order that cannot be paid; must not be {@code null}
     * @param userId  the owner of the order; may be {@code null}
     * @param cause   the underlying cause; may be {@code null}
     */
    private OrderMissingPrimaryEmailException(UUID orderId, UUID userId, Throwable cause) {
        super(
                "User has no primary email for payment on order " + orderId,
                HttpStatus.UNPROCESSABLE_CONTENT,
                cause
        );
        this.orderId = orderId;
        this.userId = userId;
    }
}