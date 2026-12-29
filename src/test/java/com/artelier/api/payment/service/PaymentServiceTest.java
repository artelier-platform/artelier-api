package com.artelier.api.payment.service;
import com.artelier.api.integration.wompi.dto.request.CardPaymentMethod;
import com.artelier.api.integration.wompi.dto.request.PsePaymentMethod;
import com.artelier.api.integration.wompi.dto.request.WompiAcceptanceTokens;
import com.artelier.api.integration.wompi.dto.request.WompiTransactionRequest;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsListResponse;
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
import com.artelier.api.payment.service.impl.PaymentServiceImpl;
import com.artelier.api.shared.config.properties.WompiProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mapstruct.factory.Mappers;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentServiceImpl – payment creation, webhook confirmation and institutions")
class PaymentServiceTest {
    private static final String CLIENT_IP = "203.0.113.5";
    private static final String REDIRECT_URL = "https://artelier.test/payment/result";
    private static final String REDIRECT_URL_FROM_BANK = "https://bank.test/pay";
    private static final String REFERENCE = "ORDER-fixed-reference-1";
    private static final String TX_ID = "wompi-tx-1";
    private static final BigDecimal TOTAL = new BigDecimal("120000.00");
    private static final long TOTAL_IN_CENTS = 12_000_000L;
    @Mock private PaymentRepository paymentRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderService orderService;
    @Mock private PaymentMapper paymentMapper;
    @Mock private WompiClient wompiClient;
    @Mock private WompiAcceptanceTokenService acceptanceTokenService;
    @Mock private WompiIntegritySignatureUtil signatureUtil;
    private final WompiMapper wompiMapper = new WompiMapper();
    private final PaymentMapper realPaymentMapper = Mappers.getMapper(PaymentMapper.class);
    private PaymentServiceImpl service;
    private final UUID orderId = UUID.randomUUID();
    private final User owner = user();
    @BeforeEach
    void setUp() {
        WompiProperties wompiProperties = new WompiProperties();
        wompiProperties.setRedirectUrl(REDIRECT_URL);
        service = new PaymentServiceImpl(
                paymentRepository, orderRepository, orderService, paymentMapper,
                wompiClient, acceptanceTokenService, signatureUtil, wompiMapper, wompiProperties,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
        lenient().when(paymentMapper.toEntity(any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> realPaymentMapper.toEntity(
                        invocation.getArgument(0), invocation.getArgument(1),
                        invocation.getArgument(2), invocation.getArgument(3),
                        invocation.getArgument(4), invocation.getArgument(5)));
        lenient().doAnswer(invocation -> {
            realPaymentMapper.updateEntity(
                    invocation.getArgument(0), invocation.getArgument(1),
                    invocation.getArgument(2), invocation.getArgument(3),
                    invocation.getArgument(4));
            return null;
        }).when(paymentMapper).updateEntity(any(), any(), any(), any(), any());
    }
    private static User user() {
        return User.builder()
                .id(UUID.randomUUID())
                .username("buyer")
                .role(Role.BUYER)
                .status(UserStatus.ACTIVE)
                .emails(new ArrayList<>(List.of(UserEmail.builder()
                        .id(UUID.randomUUID()).email("buyer@artelier.com")
                        .primary(true).verified(true).verifiedAt(Instant.now()).build())))
                .build();
    }
    private Order order(OrderStatus status, BigDecimal total) {
        return Order.builder()
                .id(orderId)
                .user(owner)
                .status(status)
                .subtotal(total)
                .total(total)
                .build();
    }
    private static PaymentRequest cardRequest() {
        return new PaymentRequest(
                CardPaymentMethod.builder().token("tok_test_123").installments(1).build(), null);
    }
    private static PsePaymentMethod.PsePaymentMethodBuilder pseBuilder() {
        return PsePaymentMethod.builder()
                .userType(0)
                .userLegalIdType("CC")
                .userLegalId("1099888777")
                .financialInstitutionCode("1")
                .paymentDescription("Artelier order");
    }
    private PaymentResponse paymentResponse() {
        return new PaymentResponse(
                UUID.randomUUID(), orderId, TX_ID, REFERENCE, PaymentStatus.PENDING,
                TOTAL, null, null, null);
    }
    private static WompiTransactionResponse.PaymentMethodData methodWithRedirect() {
        WompiTransactionResponse.ExtraData extra = new WompiTransactionResponse.ExtraData();
        extra.setAsyncPaymentUrl(PaymentServiceTest.REDIRECT_URL_FROM_BANK);
        WompiTransactionResponse.PaymentMethodData method = new WompiTransactionResponse.PaymentMethodData();
        method.setType("PSE");
        method.setExtra(extra);
        return method;
    }
    private static WompiTransactionResponse wompiResponse(WompiTransactionResponse.PaymentMethodData method) {
        WompiTransactionResponse.TransactionData data = new WompiTransactionResponse.TransactionData();
        data.setId(TX_ID);
        data.setPaymentMethod(method);
        WompiTransactionResponse response = new WompiTransactionResponse();
        response.setData(data);
        return response;
    }
    private Payment pendingPayment(Order order) {
        return Payment.builder()
                .id(UUID.randomUUID())
                .order(order)
                .reference(REFERENCE)
                .status(PaymentStatus.PENDING)
                .amount(TOTAL)
                .build();
    }
    private static PaymentWebhookRequest webhook(String status, String paymentMethodType) {
        return new PaymentWebhookRequest(
                "transaction.updated",
                new PaymentWebhookRequest.TransactionData(
                        new PaymentWebhookRequest.Transaction(
                                TX_ID, REFERENCE, status, paymentMethodType, TOTAL_IN_CENTS)),
                new PaymentWebhookRequest.SignatureData("checksum", List.of()),
                1_718_730_000L);
    }
    private static void assertThrowsOn(Class<? extends Throwable> type, Executable executable) {
        assertThrows(type, executable);
    }
    @Nested
    @DisplayName("createPendingPayment – new payment attempt")
    class CreateNewAttempt {
        private void stubNewAttempt(Order order, WompiTransactionResponse wompiResponse) {
            when(orderRepository.findById(orderId))
                    .thenReturn(Optional.of(order));
            when(orderRepository.lockIfPending(orderId)).thenReturn(1);
            when(acceptanceTokenService.getTokens())
                    .thenReturn(new WompiAcceptanceTokens(
                            "acceptance-token", "personal-auth-token"));
            when(signatureUtil.generate(anyString(), anyLong(), anyString()))
                    .thenReturn("integrity-signature");
            when(wompiClient.createTransaction(any(WompiTransactionRequest.class)))
                    .thenReturn(wompiResponse);
            when(paymentRepository.save(any(Payment.class)))
                    .thenAnswer(inv -> inv.getArgument(0));
        }
        private WompiTransactionRequest capturedWompiRequest() {
            ArgumentCaptor<WompiTransactionRequest> captor = ArgumentCaptor.forClass(WompiTransactionRequest.class);
            verify(wompiClient).createTransaction(captor.capture());
            return captor.getValue();
        }
        private Payment capturedPayment() {
            ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
            verify(paymentRepository).save(captor.capture());
            return captor.getValue();
        }
        @Test
        @DisplayName("card payment: builds the Wompi request, moves the order to PROCESSING and stores the payment")
        void cardPaymentHappyPath() {
            Order order = order(OrderStatus.PENDING_PAYMENT, TOTAL);
            PaymentRequest request = cardRequest();
            WompiTransactionResponse wompi = wompiResponse(methodWithRedirect());
            stubNewAttempt(order, wompi);
            PaymentResponse expected = paymentResponse();
            when(paymentMapper.toResponse(any(Payment.class))).thenReturn(expected);
            PaymentResponse result = service.createPendingPayment(orderId, request, CLIENT_IP, owner);
            assertSame(expected, result);
            WompiTransactionRequest sent = capturedWompiRequest();
            assertEquals("acceptance-token", sent.getAcceptanceToken());
            assertEquals("personal-auth-token", sent.getAcceptPersonalAuth());
            assertEquals(TOTAL_IN_CENTS, sent.getAmountInCents());
            assertEquals("COP", sent.getCurrency());
            assertEquals("buyer@artelier.com", sent.getCustomerEmail());
            assertEquals("integrity-signature", sent.getSignature());
            assertSame(request.paymentMethod(), sent.getPaymentMethod());
            assertEquals(REDIRECT_URL, sent.getRedirectUrl());
            assertEquals(CLIENT_IP, sent.getIp());
            assertNull(sent.getCustomerData());
            assertTrue(sent.getReference().matches("ORDER-" + orderId + "-\\d+"),
                    "reference must be ORDER-{orderId}-{timestamp}");
            verify(signatureUtil).generate(sent.getReference(), TOTAL_IN_CENTS, "COP");
            Payment saved = capturedPayment();
            assertSame(order, saved.getOrder());
            assertEquals(TOTAL, saved.getAmount());
            assertEquals(PaymentStatus.PENDING, saved.getStatus());
            assertNull(saved.getPaymentMethod());
            assertEquals(sent.getReference(), saved.getReference());
            assertEquals(TX_ID, saved.getWompiTransactionId());
            assertEquals(REDIRECT_URL_FROM_BANK, saved.getRedirectUrl());
        }
        @Test
        @DisplayName("the attempt is reserved before Wompi is called")
        void callsAreMadeInOrder() {
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner);
            InOrder inOrder = inOrder(wompiClient, orderService, paymentRepository);
            inOrder.verify(orderService).updateOrderStatusInternal(orderId, OrderStatus.PROCESSING);
            inOrder.verify(paymentRepository).save(any(Payment.class));
            inOrder.verify(wompiClient).createTransaction(any(WompiTransactionRequest.class));
        }
        @ParameterizedTest(name = "total {0} -> {1} cents")
        @CsvSource({
                "120000.00, 12000000",
                "1500.75,   150075",
                "0.01,      1"
        })
        @DisplayName("the order total is converted to cents by moving the decimal point two places")
        void amountIsConvertedToCents(String total, long expectedCents) {
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, new BigDecimal(total)), wompiResponse(null));
            service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner);
            assertEquals(expectedCents, capturedWompiRequest().getAmountInCents());
            verify(signatureUtil).generate(anyString(), eq(expectedCents), eq("COP"));
        }
        @Test
        @DisplayName("PSE with customer data: forwards full name and phone to Wompi")
        void pseForwardsCustomerData() {
            PaymentRequest request = new PaymentRequest(
                    pseBuilder().referenceOne("198.51.100.7").build(),
                    new PaymentRequest.CustomerData("Ana Pérez", "+573001234567"));
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, request, CLIENT_IP, owner);
            WompiTransactionRequest.CustomerData customer = capturedWompiRequest().getCustomerData();
            assertNotNull(customer);
            assertEquals("Ana Pérez", customer.getFullName());
            assertEquals("+573001234567", customer.getPhoneNumber());
        }
        @Test
        @DisplayName("PSE without customer data: no customer data is sent")
        void pseWithoutCustomerData() {
            PaymentRequest request = new PaymentRequest(pseBuilder().build(), null);
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, request, CLIENT_IP, owner);
            assertNull(capturedWompiRequest().getCustomerData());
        }
        @Test
        @DisplayName("card payment ignores any customer data sent by the client")
        void cardIgnoresCustomerData() {
            PaymentRequest request = new PaymentRequest(
                    CardPaymentMethod.builder().token("tok_test_123").installments(1).build(),
                    new PaymentRequest.CustomerData("Ana Pérez", "+573001234567"));
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, request, CLIENT_IP, owner);
            assertNull(capturedWompiRequest().getCustomerData());
        }
        @ParameterizedTest(name = "referenceOne [{0}] is replaced by the client IP")
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        @DisplayName("PSE with a missing or blank referenceOne: the client IP is used")
        void pseFillsReferenceOneWithClientIp(String referenceOne) {
            PsePaymentMethod pse = pseBuilder().referenceOne(referenceOne).build();
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, new PaymentRequest(pse, null), CLIENT_IP, owner);
            PsePaymentMethod sent = (PsePaymentMethod) capturedWompiRequest().getPaymentMethod();
            assertEquals(CLIENT_IP, sent.getReferenceOne());
        }
        @Test
        @DisplayName("PSE with its own referenceOne: it is not overwritten")
        void pseKeepsProvidedReferenceOne() {
            PsePaymentMethod pse = pseBuilder().referenceOne("198.51.100.7").build();
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, new PaymentRequest(pse, null), CLIENT_IP, owner);
            PsePaymentMethod sent = (PsePaymentMethod) capturedWompiRequest().getPaymentMethod();
            assertEquals("198.51.100.7", sent.getReferenceOne());
        }
        @Test
        @DisplayName("redirect URL is null when Wompi returns no payment method")
        void redirectUrlNullWithoutPaymentMethod() {
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(null));
            service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner);
            assertNull(capturedPayment().getRedirectUrl());
        }
        @Test
        @DisplayName("redirect URL is null when the Wompi payment method has no extra data")
        void redirectUrlNullWithoutExtra() {
            WompiTransactionResponse.PaymentMethodData method = new WompiTransactionResponse.PaymentMethodData();
            method.setType("CARD");
            stubNewAttempt(order(OrderStatus.PENDING_PAYMENT, TOTAL), wompiResponse(method));
            service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner);
            assertNull(capturedPayment().getRedirectUrl());
        }
        @Test
        @DisplayName("404 – order missing in the repository: Wompi is never called")
        void orderNotFound() {
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());
            assertThrowsOn(OrderNotFoundException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner));
            verifyNoInteractions(wompiClient, acceptanceTokenService, signatureUtil, paymentMapper);
            verify(orderService, never()).updateOrderStatusInternal(any(), any());
            verify(paymentRepository, never()).save(any(Payment.class));
        }
        @ParameterizedTest(name = "order in {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING_PAYMENT")
        @DisplayName("409 – only orders pending payment can start a payment: Wompi is never called")
        void orderNotPendingPayment(OrderStatus status) {
            when(orderRepository.findById(orderId)).thenReturn(Optional.of(order(status, TOTAL)));
            assertThrowsOn(InvalidOrderStateException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner));
            verifyNoInteractions(wompiClient, acceptanceTokenService, signatureUtil, paymentMapper);
            verify(orderService, never()).updateOrderStatusInternal(any(), any());
            verify(paymentRepository, never()).save(any(Payment.class));
        }
        @Test
        @DisplayName("400 – the order was cancelled before it could be locked: Wompi is never called")
        void orderCancelledBeforeLock() {
            when(orderRepository.findById(orderId))
                    .thenReturn(Optional.of(order(OrderStatus.PENDING_PAYMENT, TOTAL)));
            when(orderRepository.lockIfPending(orderId)).thenReturn(0);
            assertThrowsOn(ArtelierException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner));
            verifyNoInteractions(wompiClient, acceptanceTokenService, signatureUtil, paymentMapper);
            verify(paymentRepository, never()).save(any(Payment.class));
        }
        @Test
        @DisplayName("timeout: the outcome is unknown, so the attempt stays PENDING")
        void timeoutKeepsAttemptPending() {
            when(orderRepository.findById(orderId))
                    .thenReturn(Optional.of(order(OrderStatus.PENDING_PAYMENT, TOTAL)));
            when(orderRepository.lockIfPending(orderId)).thenReturn(1);
            when(acceptanceTokenService.getTokens())
                    .thenReturn(new WompiAcceptanceTokens("acceptance-token", "personal-auth-token"));
            when(signatureUtil.generate(anyString(), anyLong(), anyString())).thenReturn("integrity-signature");
            when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
            when(wompiClient.createTransaction(any(WompiTransactionRequest.class)))
                    .thenThrow(new RuntimeException("timeout"));
            assertThrowsOn(RuntimeException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner));
            verify(orderService, never()).updateOrderStatusInternal(orderId, OrderStatus.PENDING_PAYMENT);
        }
        @Test
        @DisplayName("Wompi rejects the request: the order can be paid again")
        void rejectionReleasesAttempt() {
            when(orderRepository.findById(orderId))
                    .thenReturn(Optional.of(order(OrderStatus.PENDING_PAYMENT, TOTAL)));
            when(orderRepository.lockIfPending(orderId)).thenReturn(1);
            when(acceptanceTokenService.getTokens())
                    .thenReturn(new WompiAcceptanceTokens("acceptance-token", "personal-auth-token"));
            when(signatureUtil.generate(anyString(), anyLong(), anyString())).thenReturn("integrity-signature");
            Payment reserved = pendingPayment(order(OrderStatus.PROCESSING, TOTAL));
            when(paymentRepository.save(any(Payment.class))).thenReturn(reserved);
            when(paymentRepository.findByReference(REFERENCE)).thenReturn(Optional.of(reserved));
            when(wompiClient.createTransaction(any(WompiTransactionRequest.class))).thenThrow(
                    WompiException.of("INVALID", "rejected", HttpStatus.UNPROCESSABLE_CONTENT));
            assertThrowsOn(WompiException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner));
            assertEquals(PaymentStatus.ERROR, reserved.getStatus());
            verify(orderService).updateOrderStatusInternal(orderId, OrderStatus.PENDING_PAYMENT);
        }
        @ParameterizedTest(name = "requester {0}")
        @EnumSource(value = UserStatus.class, names = {"PENDING_VERIFICATION", "SUSPENDED"})
        @DisplayName("403 – only an ACTIVE account can start a payment: Wompi is never called")
        void onlyActiveAccountsCanPay(UserStatus status) {
            User requester = user();
            requester.setStatus(status);
            assertThrowsOn(ArtelierException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, requester));
            verifyNoInteractions(wompiClient, signatureUtil, paymentMapper);
            verify(orderService, never()).updateOrderStatusInternal(any(), any());
            verify(paymentRepository, never()).save(any(Payment.class));
        }
        @Test
        @DisplayName("422 – the order owner has no primary email: a clear error, not a 500; Wompi is never called")
        void ownerWithoutPrimaryEmail() {
            User noEmail = user();
            noEmail.getEmails().clear();
            Order order = Order.builder().id(orderId).user(noEmail)
                    .status(OrderStatus.PENDING_PAYMENT).subtotal(TOTAL).total(TOTAL).build();
            when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
            when(orderRepository.lockIfPending(orderId)).thenReturn(1);
            lenient().when(acceptanceTokenService.getTokens())
                    .thenReturn(new WompiAcceptanceTokens("acceptance-token", "personal-auth-token"));
            lenient().when(signatureUtil.generate(anyString(), anyLong(), anyString()))
                    .thenReturn("integrity-signature");
            assertThrowsOn(ArtelierException.class,
                    () -> service.createPendingPayment(orderId, cardRequest(), CLIENT_IP, owner));
            verifyNoInteractions(wompiClient);
            verify(orderService, never()).updateOrderStatusInternal(any(), any());
            verify(paymentRepository, never()).save(any(Payment.class));
        }
    }
    @Nested
    @DisplayName("confirmPayment – Wompi webhook")
    class ConfirmPayment {
        private Payment stubPendingPayment(OrderStatus orderStatus) {
            Payment payment = pendingPayment(order(orderStatus, TOTAL));
            when(paymentRepository.findByReference(REFERENCE)).thenReturn(Optional.of(payment));
            return payment;
        }
        @Test
        @DisplayName("APPROVED: payment is approved and stamped, and the order becomes PAID")
        void approved() {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            Instant before = Instant.now();
            service.confirmPayment(webhook("APPROVED", "CARD"));
            assertEquals(PaymentStatus.APPROVED, payment.getStatus());
            assertNotNull(payment.getPaidAt());
            assertFalse(payment.getPaidAt().isBefore(before));
            assertEquals(TX_ID, payment.getWompiTransactionId());
            assertEquals(PaymentMethod.CARD, payment.getPaymentMethod());
            verify(orderService).updateOrderStatusInternal(orderId, OrderStatus.PAID);
            verify(paymentRepository).save(payment);
        }
        @ParameterizedTest(name = "{0}")
        @CsvSource({"DECLINED, DECLINED", "VOIDED, VOIDED"})
        @DisplayName("DECLINED / VOIDED: payment is closed without paidAt and the order can be paid again")
        void declinedOrVoided(String wompiStatus, PaymentStatus expected) {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            service.confirmPayment(webhook(wompiStatus, "CARD"));
            assertEquals(expected, payment.getStatus());
            assertNull(payment.getPaidAt());
            verify(orderService).updateOrderStatusInternal(orderId, OrderStatus.PENDING_PAYMENT);
            verify(paymentRepository).save(payment);
        }
        @ParameterizedTest(name = "status {0}")
        @ValueSource(strings = {"ERROR", "SOMETHING_UNKNOWN"})
        @DisplayName("ERROR / unrecognised status: payment is marked ERROR and the order can be paid again")
        void errorOrUnknownStatus(String wompiStatus) {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            service.confirmPayment(webhook(wompiStatus, "CARD"));
            assertEquals(PaymentStatus.ERROR, payment.getStatus());
            assertNull(payment.getPaidAt());
            verify(orderService).updateOrderStatusInternal(orderId, OrderStatus.PENDING_PAYMENT);
            verify(paymentRepository).save(payment);
        }
        @ParameterizedTest(name = "{0}")
        @EnumSource(PaymentMethod.class)
        @DisplayName("known payment method types are stored on the payment")
        void knownPaymentMethodIsStored(PaymentMethod method) {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            service.confirmPayment(webhook("APPROVED", method.name()));
            assertEquals(method, payment.getPaymentMethod());
        }
        @Test
        @DisplayName("payment method outside the enum (e.g. BANCOLOMBIA_TRANSFER): stored as null, webhook still processed")
        void unknownPaymentMethodIsStoredAsNull() {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            payment.setPaymentMethod(PaymentMethod.CARD);
            service.confirmPayment(webhook("APPROVED", "BANCOLOMBIA_TRANSFER"));
            assertNull(payment.getPaymentMethod());
            assertEquals(PaymentStatus.APPROVED, payment.getStatus());
            verify(orderService).updateOrderStatusInternal(orderId, OrderStatus.PAID);
        }
        @Test
        @DisplayName("missing payment method type: the existing payment method is kept")
        void missingPaymentMethodKeepsExisting() {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            payment.setPaymentMethod(PaymentMethod.PSE);
            service.confirmPayment(webhook("APPROVED", null));
            assertEquals(PaymentMethod.PSE, payment.getPaymentMethod());
            assertEquals(PaymentStatus.APPROVED, payment.getStatus());
        }
        @ParameterizedTest(name = "payment already {0}")
        @EnumSource(value = PaymentStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING")
        @DisplayName("duplicate webhook for a payment in a final state is ignored (idempotency)")
        void finalStateIsIgnored(PaymentStatus finalStatus) {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            payment.setStatus(finalStatus);
            payment.setWompiTransactionId("original-tx");
            service.confirmPayment(webhook("APPROVED", "CARD"));
            assertEquals(finalStatus, payment.getStatus());
            assertEquals("original-tx", payment.getWompiTransactionId());
            assertNull(payment.getPaidAt());
            verifyNoInteractions(orderService);
            verify(paymentRepository, never()).save(any(Payment.class));
        }
        @Test
        @DisplayName("amount or transaction id that do not match the payment are rejected")
        void mismatchedWebhookIsRejected() {
            Payment payment = stubPendingPayment(OrderStatus.PROCESSING);
            payment.setAmount(new BigDecimal("1.00"));
            assertThrowsOn(ArtelierException.class,
                    () -> service.confirmPayment(webhook("APPROVED", "CARD")));
            payment.setAmount(TOTAL);
            payment.setWompiTransactionId("another-tx");
            assertThrowsOn(ArtelierException.class,
                    () -> service.confirmPayment(webhook("APPROVED", "CARD")));
            assertEquals(PaymentStatus.PENDING, payment.getStatus());
            verifyNoInteractions(orderService);
        }
        @Test
        @DisplayName("404 – unknown reference: nothing is updated")
        void unknownReference() {
            when(paymentRepository.findByReference(REFERENCE)).thenReturn(Optional.empty());
            assertThrowsOn(PaymentNotFoundException.class,
                    () -> service.confirmPayment(webhook("APPROVED", "CARD")));
            verifyNoInteractions(orderService);
            verify(paymentRepository, never()).save(any(Payment.class));
        }
        @ParameterizedTest(name = "order in {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PROCESSING")
        @DisplayName("409 – webhook for an order that is not PROCESSING: nothing is updated")
        void orderNotProcessing(OrderStatus status) {
            Payment payment = stubPendingPayment(status);
            assertThrowsOn(InvalidOrderStateException.class,
                    () -> service.confirmPayment(webhook("APPROVED", "CARD")));
            assertEquals(PaymentStatus.PENDING, payment.getStatus());
            assertNull(payment.getWompiTransactionId());
            verifyNoInteractions(orderService);
            verify(paymentRepository, never()).save(any(Payment.class));
        }
    }
    @Nested
    @DisplayName("getFinancialInstitutions")
    class GetFinancialInstitutions {
        @Test
        @DisplayName("returns the institutions list received from Wompi")
        void returnsWompiData() {
            WompiFinancialInstitutionsResponse bank = new WompiFinancialInstitutionsResponse();
            bank.setCode("1");
            bank.setName("Banco que permite pagos con PSE");
            List<WompiFinancialInstitutionsResponse> institutions = List.of(bank);
            WompiFinancialInstitutionsListResponse wompi = new WompiFinancialInstitutionsListResponse();
            wompi.setData(institutions);
            when(wompiClient.getFinancialInstitutions()).thenReturn(wompi);
            List<WompiFinancialInstitutionsResponse> result = service.getFinancialInstitutions();
            assertSame(institutions, result);
            verify(wompiClient).getFinancialInstitutions();
        }
    }
}
