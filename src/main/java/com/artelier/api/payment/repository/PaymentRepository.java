package com.artelier.api.payment.repository;

import com.artelier.api.integration.wompi.enums.PaymentStatus;
import com.artelier.api.payment.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Payment} entities.
 *
 * <p>Provides lookup queries by gateway reference and order status, as well as
 * targeted updates to avoid racing with concurrent webhook notifications.</p>
 *
 * @see Payment
 */
@SuppressWarnings("unused")
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    /**
     * Retrieves a payment by its merchant reference, eagerly fetching the
     * associated {@code order} to avoid lazy-loading issues outside a session.
     *
     * @param reference unique payment reference
     * @return an {@link Optional} containing the matching payment, if present
     */
    @Query("SELECT p FROM Payment p JOIN FETCH p.order WHERE p.reference = :reference")
    Optional<Payment> findByReference(@Param("reference") String reference);

    /**
     * Retrieves a payment for the given order that matches the specified
     * {@link PaymentStatus}.
     *
     * @param orderId identifier of the order
     * @param status  payment status to filter on
     * @return an {@link Optional} containing the matching payment, if present
     */
    @Query("SELECT p FROM Payment p WHERE p.order.id = :orderId AND p.status = :status")
    Optional<Payment> findActiveByOrderId(
            @Param("orderId") UUID orderId,
            @Param("status") PaymentStatus status
    );

    /**
     * Retrieves the most recently created payment for the given order.
     *
     * @param orderId identifier of the order
     * @return an {@link Optional} containing the latest payment, if any exist
     */
    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    /**
     * Updates gateway metadata for a payment without touching its status, so a
     * webhook that arrives before the checkout response is not overwritten.
     *
     * @param reference     unique payment reference
     * @param transactionId Wompi transaction identifier
     * @param redirectUrl   checkout redirect URL returned by the gateway
     * @return the number of updated rows ({@code 1} if matched, {@code 0}
     *         otherwise)
     */
    @Modifying
    @Query("""
        update Payment p set p.wompiTransactionId = :transactionId, p.redirectUrl = :redirectUrl
        where p.reference = :reference
        """)
    int updateGatewayData(@Param("reference") String reference,
                          @Param("transactionId") String transactionId,
                          @Param("redirectUrl") String redirectUrl);
}