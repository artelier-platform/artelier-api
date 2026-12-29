package com.artelier.api.payment.service.impl;

import com.artelier.api.integration.wompi.dto.request.WompiAcceptanceTokens;
import com.artelier.api.integration.wompi.dto.request.WompiTransactionRequest;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsResponse;
import com.artelier.api.integration.wompi.dto.response.WompiTransactionResponse;
import com.artelier.api.integration.wompi.enums.PaymentMethod;
import com.artelier.api.integration.wompi.enums.PaymentStatus;
import com.artelier.api.integration.wompi.exception.WompiException;
import com.artelier.api.integration.wompi.mapper.WompiMapper;
import com.artelier.api.integration.wompi.service.WompiAcceptanceTokenService;
import com.artelier.api.integration.wompi.service.WompiClient;
import com.artelier.api.integration.wompi.util.WompiIntegritySignatureUtil;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.InvalidOrderStateException;
import com.artelier.api.order.exception.OrderMissingPrimaryEmailException;
import com.artelier.api.order.exception.OrderNotFoundException;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.order.service.OrderService;
import com.artelier.api.payment.dto.request.PaymentRequest;
import com.artelier.api.payment.dto.request.PaymentWebhookRequest;
import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.payment.entity.Payment;
import com.artelier.api.payment.exception.PaymentNotFoundException;
import com.artelier.api.payment.mapper.PaymentMapper;
import com.artelier.api.payment.repository.PaymentRepository;
import com.artelier.api.payment.service.PaymentService;
import com.artelier.api.shared.config.properties.WompiProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Default implementation of {@link PaymentService} coordinating payment
 * creation, Wompi gateway transactions, webhook confirmation, and order status
 * transitions.
 *
 * <p>Payment creation intentionally avoids holding database transactions or row
 * locks across remote Wompi calls, using short {@link TransactionTemplate}
 * boundaries to reserve, update, or release payment attempts.</p>
 *
 * @see PaymentService
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentServiceImpl implements PaymentService {

    /**
     * ISO currency code used for Wompi transactions.
     */
    private static final String CURRENCY = "COP";

    /**
     * Prefix used when generating unique merchant payment references.
     */
    private static final String REFERENCE_PREFIX = "ORDER-";

    /**
     * Immutable lookup table mapping Wompi payment method names to
     * {@link PaymentMethod} enum values.
     */
    private static final Map<String, PaymentMethod> PAYMENT_METHOD_BY_NAME =
            Arrays.stream(PaymentMethod.values())
                    .collect(Collectors.toUnmodifiableMap(Enum::name, Function.identity()));

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final PaymentMapper paymentMapper;
    private final WompiClient wompiClient;
    private final WompiAcceptanceTokenService acceptanceTokenService;
    private final WompiIntegritySignatureUtil signatureUtil;
    private final WompiMapper wompiMapper;
    private final WompiProperties wompi;
    private final TransactionTemplate transactionTemplate;

    /**
     * {@inheritDoc}
     *
     * <p>Executes outside an outer transaction in three phases so no database
     * transaction or row lock is held while calling Wompi: reserves a pending
     * attempt, creates the gateway transaction, and persists the returned
     * gateway metadata. Client-rejected attempts are released back to
     * {@link OrderStatus#PENDING_PAYMENT}, whereas ambiguous network/timeout
     * failures remain {@link PaymentStatus#PENDING} until reconciled by a
     * webhook.</p>
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PaymentResponse createPendingPayment(UUID orderId, PaymentRequest request, String clientIp, User requester) {
        if (!requester.isActive()) {
            throw ArtelierException.forbidden("Only active accounts can make payments");
        }
        orderService.getOrderById(orderId, requester);
        Optional<PaymentResponse> pending = paymentRepository
                .findActiveByOrderId(orderId, PaymentStatus.PENDING)
                .map(paymentMapper::toResponse);
        if (pending.isPresent()) {
            return pending.get();
        }
        Reservation reservation = transactionTemplate.execute(status -> reserveAttempt(orderId));
        Payment payment = reservation.payment();
        WompiTransactionRequest wompiRequest;
        try {
            wompiRequest = buildWompiRequest(reservation, request, clientIp);
        } catch (RuntimeException e) {
            releaseAttempt(orderId, payment.getReference());
            throw e;
        }
        log.info("Creating Wompi transaction for order {} method={}",
                orderId, request.paymentMethod().getClass().getSimpleName());
        WompiTransactionResponse.TransactionData txData;
        try {
            txData = wompiClient.createTransaction(wompiRequest).getData();
        } catch (WompiException e) {
            if (wasRejected(e)) {
                releaseAttempt(orderId, payment.getReference());
            }
            throw e;
        }
        // Any other failure (timeout, network) is ambiguous: Wompi may have created the
        // transaction, so the attempt stays PENDING until the webhook resolves it.
        String redirectUrl = extractRedirectUrl(txData);
        transactionTemplate.executeWithoutResult(status ->
                paymentRepository.updateGatewayData(payment.getReference(), txData.getId(), redirectUrl));
        payment.setWompiTransactionId(txData.getId());
        payment.setRedirectUrl(redirectUrl);
        return paymentMapper.toResponse(payment);
    }

    /**
     * Reserves a payment attempt inside a short transaction by locking the
     * pending order, transitioning it to {@link OrderStatus#PROCESSING}, and
     * saving a new {@link PaymentStatus#PENDING} record.
     *
     * @param orderId identifier of the order being paid
     * @return reservation details required to build the Wompi request
     */
    private Reservation reserveAttempt(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw InvalidOrderStateException.forPayment(order.getStatus());
        }
        if (orderRepository.lockIfPending(orderId) == 0) {
            throw ArtelierException.badRequest("Order is no longer pending payment");
        }
        String customerEmail = order.getUser().getPrimaryEmail()
                .filter(email -> !email.isBlank())
                .orElseThrow(() -> OrderMissingPrimaryEmailException.forOrderAndUser(
                        orderId,
                        order.getUser().getId()
                ));
        String reference = REFERENCE_PREFIX + orderId + "-" + System.currentTimeMillis();
        orderService.updateOrderStatusInternal(orderId, OrderStatus.PROCESSING);
        Payment payment = paymentRepository.save(paymentMapper.toEntity(
                order, order.getTotal(), PaymentStatus.PENDING, reference, null, null));
        return new Reservation(payment, toAmountInCents(order.getTotal()), customerEmail);
    }

    /**
     * Builds a signed {@link WompiTransactionRequest} using fresh acceptance
     * tokens and the reserved payment reference.
     *
     * @param reservation reserved payment attempt metadata
     * @param request     client payment request payload
     * @param clientIp    originating client IP address
     * @return transaction request ready to send to Wompi
     */
    private WompiTransactionRequest buildWompiRequest(Reservation reservation, PaymentRequest request, String clientIp) {
        String reference = reservation.payment().getReference();
        WompiAcceptanceTokens tokens = acceptanceTokenService.getTokens();
        String signature = signatureUtil.generate(reference, reservation.amountInCents(), CURRENCY);
        return wompiMapper.toTransactionRequest(
                tokens,
                reservation.amountInCents(),
                reference,
                signature,
                reservation.customerEmail(),
                request,
                clientIp,
                wompi.getRedirectUrl()
        );
    }

    /**
     * Marks a still-pending payment attempt as {@link PaymentStatus#ERROR} and
     * restores the order to {@link OrderStatus#PENDING_PAYMENT}.
     *
     * @param orderId   identifier of the order to restore
     * @param reference merchant reference of the reserved payment
     */
    private void releaseAttempt(UUID orderId, String reference) {
        transactionTemplate.executeWithoutResult(status -> paymentRepository.findByReference(reference)
                .filter(p -> p.getStatus() == PaymentStatus.PENDING)
                .ifPresent(p -> {
                    p.setStatus(PaymentStatus.ERROR);
                    orderService.updateOrderStatusInternal(orderId, OrderStatus.PENDING_PAYMENT);
                }));
    }

    /**
     * Determines whether a Wompi error represents a deterministic client
     * rejection that makes retrying the attempt safe to release.
     *
     * @param e exception returned by the Wompi client
     * @return {@code true} for 4xx responses or {@code INVALID_KEY}
     */
    private boolean wasRejected(WompiException e) {
        return e.getStatus().is4xxClientError() || "INVALID_KEY".equals(e.getWompiCode());
    }

    /**
     * Internal snapshot of a reserved payment attempt and its computed
     * gateway values.
     */
    private record Reservation(Payment payment, long amountInCents, String customerEmail) {
    }

    /**
     * Extracts the asynchronous redirect URL from a Wompi transaction payload,
     * if present.
     *
     * @param txData transaction data returned by Wompi
     * @return async payment redirect URL, or {@code null} when unavailable
     */
    private String extractRedirectUrl(WompiTransactionResponse.TransactionData txData) {
        if (txData.getPaymentMethod() == null) {
            return null;
        }
        if (txData.getPaymentMethod().getExtra() == null) {
            return null;
        }
        return txData.getPaymentMethod().getExtra().getAsyncPaymentUrl();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Idempotently ignores webhooks for payments already in a final state.
     * Otherwise verifies the transaction amount and ID against the persisted
     * payment, maps the Wompi status to payment and order states, persists the
     * update, and transitions the order accordingly.</p>
     */
    @Override
    public void confirmPayment(PaymentWebhookRequest request) {
        var tx = request.data().transaction();
        Payment payment = paymentRepository.findByReference(tx.reference())
                .orElseThrow(() -> PaymentNotFoundException.byReference(tx.reference()));
        if (isFinalStatus(payment.getStatus())) {
            log.info("Webhook ignored — payment {} already {}", payment.getId(), payment.getStatus());
            return;
        }
        Order order = payment.getOrder();
        if (order.getStatus() != OrderStatus.PROCESSING) {
            throw InvalidOrderStateException.forPayment(order.getStatus());
        }
        verifyMatchesPayment(tx, payment);
        PaymentStatus newStatus;
        Instant paidAt = null;
        OrderStatus newOrderStatus;
        switch (tx.status()) {
            case "APPROVED" -> {
                newStatus = PaymentStatus.APPROVED;
                paidAt = Instant.now();
                newOrderStatus = OrderStatus.PAID;
            }
            case "DECLINED" -> {
                newStatus = PaymentStatus.DECLINED;
                newOrderStatus = OrderStatus.PENDING_PAYMENT;
            }
            case "VOIDED" -> {
                newStatus = PaymentStatus.VOIDED;
                newOrderStatus = OrderStatus.PENDING_PAYMENT;
            }
            default -> {
                newStatus = PaymentStatus.ERROR;
                newOrderStatus = OrderStatus.PENDING_PAYMENT;
                log.warn("Payment {} unexpected status={}", payment.getId(), tx.status());
            }
        }
        PaymentMethod paymentMethod = tx.paymentMethodType() == null
                ? payment.getPaymentMethod()
                : resolvePaymentMethod(tx.paymentMethodType());
        paymentMapper.updateEntity(
                newStatus,
                tx.id(),
                paidAt,
                paymentMethod,
                payment
        );
        orderService.updateOrderStatusInternal(order.getId(), newOrderStatus);
        paymentRepository.save(payment);
        log.info("Payment {} {} — order {}", payment.getId(), newStatus, order.getId());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public PaymentResponse findByOrderId(UUID orderId, User requester) {
        orderService.getOrderById(orderId, requester);
        return paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId)
                .map(paymentMapper::toResponse)
                .orElseThrow(() -> PaymentNotFoundException.byOrderId(orderId));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<WompiFinancialInstitutionsResponse> getFinancialInstitutions() {
        return wompiClient.getFinancialInstitutions().getData();
    }

    /**
     * Validates that the webhook transaction amount and Wompi transaction ID
     * match the persisted payment.
     *
     * <p>The merchant reference is excluded from Wompi's integrity checksum, so
     * comparing signed/reported values guards against mismatched payloads.</p>
     *
     * @param tx      transaction payload from the webhook
     * @param payment persisted payment entity
     */
    private void verifyMatchesPayment(PaymentWebhookRequest.Transaction tx, Payment payment) {
        boolean sameAmount = tx.amountInCents() != null
                && tx.amountInCents() == toAmountInCents(payment.getAmount());
        boolean sameTransaction = payment.getWompiTransactionId() == null
                || payment.getWompiTransactionId().equals(tx.id());
        if (!sameAmount || !sameTransaction) {
            log.warn("Webhook does not match payment {}", payment.getId());
            throw ArtelierException.badRequest("Webhook data does not match the payment");
        }
    }

    /**
     * Resolves a Wompi payment method name into {@link PaymentMethod}, logging
     * a warning if the value is not yet mapped.
     *
     * @param paymentMethodType raw payment method type reported by Wompi
     * @return matching {@link PaymentMethod}, or {@code null} if unknown/absent
     */
    private PaymentMethod resolvePaymentMethod(String paymentMethodType) {
        if (paymentMethodType == null) {
            return null;
        }
        PaymentMethod method = PAYMENT_METHOD_BY_NAME.get(paymentMethodType);
        if (method == null) {
            log.warn(
                    "Unknown Wompi payment method '{}' — storing null. "
                            + "Consider adding it to the PaymentMethod enum.",
                    paymentMethodType
            );
        }
        return method;
    }

    /**
     * Checks whether a {@link PaymentStatus} is terminal and should ignore
     * subsequent webhook deliveries.
     *
     * @param status current payment status
     * @return {@code true} if no further transitions are allowed
     */
    private boolean isFinalStatus(PaymentStatus status) {
        return switch (status) {
            case APPROVED, DECLINED, VOIDED, ERROR -> true;
            case PENDING -> false;
        };
    }

    /**
     * Converts a monetary amount in major currency units to integer cents for
     * Wompi APIs.
     *
     * @param amount amount to convert
     * @return value scaled by {@code 10^2} as {@code long}
     */
    private long toAmountInCents(BigDecimal amount) {
        return amount.movePointRight(2).longValue();
    }
}