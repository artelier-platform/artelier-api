package com.artelier.api.payment.repository;

import com.artelier.api.integration.wompi.enums.PaymentStatus;
import com.artelier.api.payment.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Payment} entities.
 *
 * <p>All queries are declared with explicit JPQL because the derived-query
 * naming would not express the {@code JOIN FETCH} needed to avoid lazy-loading
 * exceptions in the webhook path (which runs outside the original request's
 * persistence context).</p>
 *
 * @see Payment
 */
@SuppressWarnings("unused")
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    /**
     * Finds a payment by its merchant reference, eagerly fetching its order.
     *
     * <p>The order is fetched in the same query because the webhook handler needs
     * it immediately after the lookup to decide the order status transition, and
     * running that read outside a transaction would trigger a
     * {@code LazyInitializationException}.</p>
     *
     * @param reference the merchant reference sent to Wompi and echoed back;
     *                  must not be {@code null}
     * @return the payment with its order loaded, or {@link Optional#empty()}
     */
    @Query("SELECT p FROM Payment p JOIN FETCH p.order WHERE p.reference = :reference")
    Optional<Payment> findByReference(@Param("reference") String reference);

    /**
     * Finds the currently active (pending) payment for an order, if any.
     *
     * <p>Used to short-circuit the create-payment flow: if a pending payment
     * already exists, it is returned as-is instead of creating a second Wompi
     * transaction for the same order.</p>
     *
     * @param orderId the order identifier; must not be {@code null}
     * @param status  the status to filter on (typically {@link PaymentStatus#PENDING})
     * @return the pending payment for the order, or {@link Optional#empty()}
     */
    @Query("SELECT p FROM Payment p WHERE p.order.id = :orderId AND p.status = :status")
    Optional<Payment> findActiveByOrderId(
            @Param("orderId") UUID orderId,
            @Param("status") PaymentStatus status
    );

    /**
     * Finds any payment associated with an order, regardless of status.
     *
     * <p>Assumes at most one payment per order in practice. If the system ever
     * allows retrying a payment after a terminal status, this query must be
     * changed to pick the latest one (e.g. {@code ORDER BY p.createdAt DESC}) or
     * renamed to {@code findAllByOrderId}.</p>
     *
     * @param orderId the order identifier; must not be {@code null}
     * @return the payment for the order, or {@link Optional#empty()}
     */
    @Query("SELECT p FROM Payment p WHERE p.order.id = :orderId")
    Optional<Payment> findByOrderId(@Param("orderId") UUID orderId);
}