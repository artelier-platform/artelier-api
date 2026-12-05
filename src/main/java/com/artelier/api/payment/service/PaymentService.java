package com.artelier.api.payment.service;

import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsResponse;
import com.artelier.api.payment.dto.request.PaymentRequest;
import com.artelier.api.payment.dto.request.PaymentWebhookRequest;
import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.user.entity.User;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for the payment lifecycle, integrated with the Wompi
 * payment gateway.
 *
 * <p>The service owns three concerns:</p>
 * <ul>
 *   <li><strong>Payment initiation</strong> ({@link #createPendingPayment}):
 *       validates order eligibility, creates a transaction on Wompi, and
 *       persists a pending {@code Payment}.</li>
 *   <li><strong>Webhook reconciliation</strong> ({@link #confirmPayment}):
 *       processes the asynchronous confirmation from Wompi, transitioning both
 *       the payment and the order to their final states.</li>
 *   <li><strong>Read operations</strong> ({@link #findByOrderId},
 *       {@link #getFinancialInstitutions}).</li>
 * </ul>
 *
 * <p>All methods that take a {@code User requester} enforce ownership: a caller
 * who is neither the owner of the order nor an admin results in
 * {@link org.springframework.security.access.AccessDeniedException}. This is
 * documented per method rather than at the class level so the contract is
 * visible where it applies.</p>
 *
 * @see com.artelier.api.payment.service.impl.PaymentServiceImpl
 * @see PaymentRequest
 * @see PaymentResponse
 */
public interface PaymentService {

    /**
     * Creates a pending payment for the given order, or returns the existing
     * active payment if one already exists.
     *
     * <p>Ownership is verified before any payment logic runs, so the
     * pending-payment shortcut does not leak payment existence to unauthorized
     * callers.</p>
     *
     * @param orderId   the order to pay for; must not be {@code null}
     * @param request   the payment method and customer data; must not be
     *                  {@code null}
     * @param clientIp  the originating client IP, forwarded to Wompi for fraud
     *                  checks
     * @param requester the authenticated user performing the request; must not
     *                  be {@code null}
     * @return the pending payment (freshly created or already existing); never
     *         {@code null}
     * @throws com.artelier.api.order.exception.OrderNotFoundException       if the order does not exist
     * @throws org.springframework.security.access.AccessDeniedException      if the requester is not the owner nor an admin
     * @throws com.artelier.api.order.exception.OrderMissingPrimaryEmailException if the order owner has no usable primary email
     * @throws com.artelier.api.order.exception.InvalidOrderStateException    if the order is not in {@code PENDING_PAYMENT}
     * @throws com.artelier.api.integration.wompi.exception.WompiException    if the Wompi transaction could not be created
     */
    PaymentResponse createPendingPayment(UUID orderId, PaymentRequest request, String clientIp, User requester);

    /**
     * Processes an asynchronous Wompi webhook, reconciling the local payment
     * and order state with the transaction result reported by Wompi.
     *
     * <p>Idempotent: if the payment is already in a terminal status, the webhook
     * is acknowledged and ignored, so Wompi retries do not corrupt state.</p>
     *
     * @param request the Wompi webhook payload; must not be {@code null}
     * @throws com.artelier.api.payment.exception.PaymentNotFoundException  if no payment matches the webhook reference
     * @throws com.artelier.api.order.exception.InvalidOrderStateException   if the order is not in {@code PROCESSING}
     */
    void confirmPayment(PaymentWebhookRequest request);

    /**
     * Returns the payment associated with the given order, enforcing ownership.
     *
     * @param orderId   the order whose payment is requested; must not be
     *                  {@code null}
     * @param requester the authenticated user; must not be {@code null}
     * @return the payment mapped to its response DTO; never {@code null}
     * @throws com.artelier.api.order.exception.OrderNotFoundException       if the order does not exist
     * @throws org.springframework.security.access.AccessDeniedException      if the requester is not the owner nor an admin
     * @throws com.artelier.api.payment.exception.PaymentNotFoundException    if no payment exists for the order
     */
    PaymentResponse findByOrderId(UUID orderId, User requester);

    /**
     * Returns the list of financial institutions currently supported by Wompi
     * for PSE payments.
     *
     * @return the list of institutions; never {@code null}, possibly empty
     * @throws com.artelier.api.integration.wompi.exception.WompiException if the Wompi call fails
     */
    List<WompiFinancialInstitutionsResponse> getFinancialInstitutions();
}