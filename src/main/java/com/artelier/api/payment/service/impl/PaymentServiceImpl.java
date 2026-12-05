package com.artelier.api.payment.service.impl;

import com.artelier.api.integration.wompi.dto.request.PaymentMethodBody;
import com.artelier.api.integration.wompi.dto.request.PsePaymentMethod;
import com.artelier.api.integration.wompi.dto.request.WompiAcceptanceTokens;
import com.artelier.api.integration.wompi.dto.request.WompiTransactionRequest;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsResponse;
import com.artelier.api.integration.wompi.dto.response.WompiTransactionResponse;
import com.artelier.api.integration.wompi.enums.PaymentMethod;
import com.artelier.api.integration.wompi.enums.PaymentStatus;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Default {@link PaymentService} implementation orchestrating the full lifecycle
 * of a payment: from creating a pending transaction on Wompi to processing the
 * asynchronous webhook confirmation.
 *
 * <p>The redirect URL returned by Wompi is sourced from {@link WompiProperties}.</p>
 *
 * <p>Error handling follows the project-wide convention: domain-specific
 * exceptions ({@link OrderNotFoundException}, {@link InvalidOrderStateException},
 * {@link PaymentNotFoundException}, {@link OrderMissingPrimaryEmailException})
 * are thrown for business failures and translated to HTTP responses by the global
 * exception handler. Infrastructure failures from Wompi bubble up as
 * {@code WompiException} from the client layer.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private static final String CURRENCY = "COP";
    private static final String REFERENCE_PREFIX = "ORDER-";

    /**
     * Lookup table from Wompi payment method type strings to the internal enum.
     * Built once at class initialization from {@link PaymentMethod#values()}.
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
    private final WompiProperties wompi;

    /**
     * {@inheritDoc}
     *
     * <p>Only {@code ACTIVE} accounts can start a payment: any other status is
     * rejected with 403 before anything else happens. After that, the order
     * ownership guard runs before the pending-payment shortcut so the existence
     * of a payment is not leaked to unauthorized callers.</p>
     *
     * @throws ArtelierException (403) if the requester's account is not active
     */
    @Override
    @Transactional
    public PaymentResponse createPendingPayment(UUID orderId, PaymentRequest request, String clientIp, User requester) {
        if (!requester.isActive()) {
            throw ArtelierException.forbidden("Only active accounts can make payments");
        }

        orderService.getOrderById(orderId, requester);

        return paymentRepository.findActiveByOrderId(orderId, PaymentStatus.PENDING)
                .map(paymentMapper::toResponse)
                .orElseGet(() -> createNewPaymentAttempt(orderId, request, clientIp));
    }

    /**
     * Creates a brand-new payment attempt for the given order by initiating a
     * transaction on Wompi and persisting the resulting pending payment.
     *
     * <p>Side effects: the order status is transitioned to
     * {@link OrderStatus#PROCESSING} once Wompi has accepted the transaction, so
     * the order is locked against further payment attempts while the asynchronous
     * confirmation is pending.</p>
     *
     * @param orderId  the order to pay for
     * @param request  the payment method and customer data supplied by the client
     * @param clientIp the originating client IP
     * @return the persisted pending payment mapped to its response DTO
     * @throws OrderNotFoundException             if the order does not exist
     * @throws InvalidOrderStateException         if the order is not in {@link OrderStatus#PENDING_PAYMENT}
     * @throws OrderMissingPrimaryEmailException  if the order owner has no usable primary email
     * @throws com.artelier.api.integration.wompi.exception.WompiException if the Wompi transaction could not be created
     */
    private PaymentResponse createNewPaymentAttempt(UUID orderId, PaymentRequest request, String clientIp) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));

        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw InvalidOrderStateException.forPayment(order.getStatus());
        }

        String reference = REFERENCE_PREFIX + orderId + "-" + System.currentTimeMillis();
        long amountInCents = toAmountInCents(order.getTotal());

        WompiAcceptanceTokens tokens = acceptanceTokenService.getTokens();
        String signature = signatureUtil.generate(reference, amountInCents, CURRENCY);

        String customerEmail = order.getUser().getPrimaryEmail()
                .filter(email -> !email.isBlank())
                .orElseThrow(() -> OrderMissingPrimaryEmailException.forOrderAndUser(
                        orderId,
                        order.getUser().getId()
                ));

        WompiTransactionRequest wompiRequest = buildWompiRequest(
                tokens, amountInCents, reference, signature,
                customerEmail,
                request,
                clientIp
        );

        log.info("Creating Wompi transaction for order {} method={}",
                orderId, request.paymentMethod().getClass().getSimpleName());

        WompiTransactionResponse wompiResponse = wompiClient.createTransaction(wompiRequest);
        WompiTransactionResponse.TransactionData txData = wompiResponse.getData();

        String wompiRedirectUrl = extractRedirectUrl(txData);

        orderService.updateOrderStatusInternal(orderId, OrderStatus.PROCESSING);

        Payment payment = Payment.builder()
                .order(order)
                .amount(order.getTotal())
                .status(PaymentStatus.PENDING)
                .paymentMethod(null)
                .reference(reference)
                .wompiTransactionId(txData.getId())
                .redirectUrl(wompiRedirectUrl)
                .build();

        return paymentMapper.toResponse(paymentRepository.save(payment));
    }

    /**
     * Assembles the Wompi transaction request from acceptance tokens, integrity
     * signature, order-derived data, and the client-supplied payment method.
     *
     * <p>For PSE transactions, the {@code referenceOne} field is used by Wompi as
     * the client IP for fraud analysis; if the client omitted it, the request's
     * originating IP is injected. The same PSE branch also forwards the optional
     * customer data (full name and phone) required by the PSE flow.</p>
     *
     * @param tokens        acceptance tokens fetched from Wompi for the current merchant
     * @param amountInCents the transaction amount in cents
     * @param reference     the unique payment reference (also used for the integrity signature)
     * @param signature     the integrity signature for the given reference and amount
     * @param customerEmail the verified primary email of the order owner
     * @param request       the client-supplied payment payload
     * @param clientIp      the originating client IP
     * @return the fully built Wompi transaction request
     */
    private WompiTransactionRequest buildWompiRequest(
            WompiAcceptanceTokens tokens,
            long amountInCents,
            String reference,
            String signature,
            String customerEmail,
            PaymentRequest request,
            String clientIp
    ) {
        PaymentMethodBody paymentMethod = request.paymentMethod();

        if (paymentMethod instanceof PsePaymentMethod pse
                && (pse.getReferenceOne() == null || pse.getReferenceOne().isBlank())) {
            pse.setReferenceOne(clientIp);
        }

        WompiTransactionRequest.WompiTransactionRequestBuilder builder = WompiTransactionRequest.builder()
                .acceptanceToken(tokens.getAcceptanceToken())
                .acceptPersonalAuth(tokens.getAcceptPersonalAuth())
                .amountInCents(amountInCents)
                .currency(CURRENCY)
                .customerEmail(customerEmail)
                .reference(reference)
                .signature(signature)
                .paymentMethod(paymentMethod)
                .redirectUrl(wompi.getRedirectUrl())
                .ip(clientIp);

        if (paymentMethod instanceof PsePaymentMethod && request.customerData() != null) {
            builder.customerData(
                    WompiTransactionRequest.CustomerData.builder()
                            .fullName(request.customerData().fullName())
                            .phoneNumber(request.customerData().phoneNumber())
                            .build()
            );
        }

        return builder.build();
    }

    /**
     * Extracts the asynchronous redirect URL from a Wompi transaction response.
     *
     * <p>Only asynchronous payment methods (e.g. PSE) carry a redirect URL; for
     * synchronous methods (cards, Nequi) this method returns {@code null} and the
     * client is expected to complete the flow in-app.</p>
     *
     * @param txData the transaction data returned by Wompi
     * @return the redirect URL, or {@code null} if the payment method does not use one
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
     * <p>Status mapping:</p>
     * <ul>
     *   <li>{@code APPROVED} → payment {@code APPROVED}, order {@code PAID}</li>
     *   <li>{@code DECLINED} → payment {@code DECLINED}, order back to {@code PENDING_PAYMENT}</li>
     *   <li>{@code VOIDED}   → payment {@code VOIDED}, order back to {@code PENDING_PAYMENT}</li>
     *   <li>any other value  → payment {@code ERROR}, order back to {@code PENDING_PAYMENT}</li>
     * </ul>
     */
    @Override
    @Transactional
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

        payment.setWompiTransactionId(tx.id());
        resolvePaymentMethod(payment, tx.paymentMethodType());

        switch (tx.status()) {
            case "APPROVED" -> {
                payment.setStatus(PaymentStatus.APPROVED);
                payment.setPaidAt(Instant.now());
                orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PAID);
                log.info("Payment {} APPROVED — order {}", payment.getId(), order.getId());
            }
            case "DECLINED" -> {
                payment.setStatus(PaymentStatus.DECLINED);
                orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PENDING_PAYMENT);
                log.info("Payment {} DECLINED — order {}", payment.getId(), order.getId());
            }
            case "VOIDED" -> {
                payment.setStatus(PaymentStatus.VOIDED);
                orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PENDING_PAYMENT);
                log.info("Payment {} VOIDED — order {}", payment.getId(), order.getId());
            }
            default -> {
                payment.setStatus(PaymentStatus.ERROR);
                orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PENDING_PAYMENT);
                log.warn("Payment {} unexpected status={}", payment.getId(), tx.status());
            }
        }

        paymentRepository.save(payment);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public PaymentResponse findByOrderId(UUID orderId, User requester) {
        orderService.getOrderById(orderId, requester);

        return paymentRepository.findByOrderId(orderId)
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
     * Maps the Wompi payment method type string to the internal {@link PaymentMethod}
     * enum, tolerating unknown values by storing {@code null}.
     *
     * <p>Wompi may introduce new payment methods before the Artelier enum is updated.
     * Because this method is invoked from the webhook handler, rejecting unknown
     * methods would cause Wompi to retry indefinitely and lose the payment. Instead,
     * the unknown value is logged at {@code WARN} level so operators can add it to the
     * enum proactively, and {@code null} is stored — which is already a valid state
     * for a payment whose method has not been confirmed yet.</p>
     *
     * @param payment           the payment to update
     * @param paymentMethodType the raw method type string from Wompi; may be {@code null}
     */
    private void resolvePaymentMethod(Payment payment, String paymentMethodType) {
        if (paymentMethodType == null) {
            return;
        }

        PaymentMethod method = PAYMENT_METHOD_BY_NAME.get(paymentMethodType);
        if (method == null) {
            log.warn(
                    "Unknown Wompi payment method '{}' — storing null. "
                            + "Consider adding it to the PaymentMethod enum.",
                    paymentMethodType
            );
        }
        payment.setPaymentMethod(method);
    }

    /**
     * Returns whether the given payment status is terminal and the payment should
     * no longer be mutated by incoming webhooks.
     *
     * @param status the payment status to evaluate
     * @return {@code true} for {@code APPROVED}, {@code DECLINED}, {@code VOIDED} or {@code ERROR};
     *         {@code false} for {@code PENDING}
     */
    private boolean isFinalStatus(PaymentStatus status) {
        return switch (status) {
            case APPROVED, DECLINED, VOIDED, ERROR -> true;
            case PENDING -> false;
        };
    }

    /**
     * Converts a monetary amount to its minor-unit representation in cents,
     * assuming a two-decimal currency (COP).
     *
     * @param amount the amount in major units
     * @return the equivalent amount in cents
     */
    private long toAmountInCents(BigDecimal amount) {
        return amount.movePointRight(2).longValue();
    }
}