package com.artelier.api.order.service;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.order.dto.request.OrderRequest;
import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.mapper.OrderItemMapper;
import com.artelier.api.order.mapper.OrderMapper;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.order.service.impl.OrderServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mapstruct.factory.Mappers;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
@ExtendWith(MockitoExtension.class)
@DisplayName("OrderServiceImpl")
class OrderServiceTest {
    private static final String EMAIL = "buyer@artelier.com";
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private OrderItemMapper orderItemMapper;
    private final OrderMapper realOrderMapper = Mappers.getMapper(OrderMapper.class);
    private final OrderItemMapper realOrderItemMapper = Mappers.getMapper(OrderItemMapper.class);
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private OrderCancellationService orderCancellationService;
    private OrderServiceImpl orderService;
    @BeforeEach
    void setUp() {
        orderService = new OrderServiceImpl(
                orderRepository, orderItemMapper, orderMapper, userRepository, productRepository,
                orderCancellationService);
        lenient().when(orderMapper.toEntity(any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> realOrderMapper.toEntity(
                        invocation.getArgument(0), invocation.getArgument(1),
                        invocation.getArgument(2), invocation.getArgument(3),
                        invocation.getArgument(4), invocation.getArgument(5)));
        lenient().when(orderItemMapper.toEntity(any(), any(), any(), any()))
                .thenAnswer(invocation -> realOrderItemMapper.toEntity(
                        invocation.getArgument(0), invocation.getArgument(1),
                        invocation.getArgument(2), invocation.getArgument(3)));
    }
    private static User user(Role role) {
        String name = role.name().toLowerCase();
        return User.builder()
                .id(UUID.randomUUID())
                .username(name)
                .role(role)
                .status(UserStatus.ACTIVE)
                .emails(new ArrayList<>(List.of(primaryEmail(name + "@artelier.com"))))
                .build();
    }
    private static UserEmail primaryEmail(String address) {
        return UserEmail.builder()
                .id(UUID.randomUUID())
                .email(address)
                .primary(true)
                .verified(true)
                .verifiedAt(Instant.now())
                .build();
    }
    private static Product product(String name, String price, StockType stockType, Integer stock, boolean active) {
        return Product.builder()
                .id(UUID.randomUUID())
                .name(name)
                .price(new BigDecimal(price))
                .stockType(stockType)
                .stockQuantity(stock)
                .isActive(active)
                .build();
    }
    private static Order order(User owner, OrderStatus status) {
        return Order.builder()
                .id(UUID.randomUUID())
                .user(owner)
                .status(status)
                .build();
    }
    private static OrderResponse responseOf(Order order) {
        return OrderResponse.builder().id(order.getId()).status(order.getStatus()).build();
    }
    private static OrderRequest.OrderItemRequest item(Product product, int quantity, String notes) {
        return new OrderRequest.OrderItemRequest(product.getId(), quantity, notes);
    }
    private void givenUser(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }
    private static void assertArtelier(HttpStatus status, String message, Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(status, exception.getStatus());
        assertEquals(message, exception.getMessage());
    }
    private static void assertNotFound(String messagePrefix, Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        assertTrue(exception.getMessage().startsWith(messagePrefix),
                "expected message starting with '" + messagePrefix + "' but was '" + exception.getMessage() + "'");
    }
    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }
    private static void assertArtelierOn(Executable action, HttpStatus status, String message) {
        assertArtelier(status, message, action);
    }
    @Nested
    @DisplayName("createOrder(request, userId)")
    class CreateOrder {
        @Test
        @DisplayName("creates a PENDING_PAYMENT order with items, totals and decremented stock")
        void createsOrder() {
            User buyer = user(Role.BUYER);
            Product mug = product("Ceramic Mug", "29.99", StockType.AVAILABLE, 5, true);
            OrderRequest request = new OrderRequest(
                    List.of(item(mug, 2, "Gift wrap")), "Cra 123 #45-67", "After 5 PM");
            OrderResponse expected = OrderResponse.builder().id(UUID.randomUUID()).build();
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(mug.getId())).thenReturn(Optional.of(mug));
            when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(orderMapper.toResponse(any(Order.class))).thenReturn(expected);
            OrderResponse result = orderService.createOrder(request, buyer.getId());
            assertSame(expected, result);
            ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
            verify(orderRepository).save(captor.capture());
            Order persisted = captor.getValue();
            assertSame(buyer, persisted.getUser());
            assertEquals(OrderStatus.PENDING_PAYMENT, persisted.getStatus());
            assertEquals(EMAIL, persisted.getCustomerEmail());
            assertEquals("Cra 123 #45-67", persisted.getShippingAddress());
            assertEquals("After 5 PM", persisted.getNotes());
            assertAmount("59.98", persisted.getSubtotal());
            assertAmount("59.98", persisted.getTotal());
            assertEquals(1, persisted.getItems().size());
            var persistedItem = persisted.getItems().getFirst();
            assertSame(persisted, persistedItem.getOrder());
            assertSame(mug, persistedItem.getProduct());
            assertEquals(2, persistedItem.getQuantity());
            assertAmount("29.99", persistedItem.getUnitPrice());
            assertEquals("Gift wrap", persistedItem.getCustomNotes());
            assertEquals(3, mug.getStockQuantity());
            verify(orderMapper).toResponse(persisted);
        }
        @Test
        @DisplayName("sums every line into subtotal and total")
        void sumsMultipleItems() {
            User buyer = user(Role.BUYER);
            Product mug = product("Mug", "10.00", StockType.AVAILABLE, 10, true);
            Product plate = product("Plate", "5.50", StockType.AVAILABLE, 10, true);
            OrderRequest request = new OrderRequest(
                    List.of(item(mug, 3, null), item(plate, 2, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(mug.getId())).thenReturn(Optional.of(mug));
            when(productRepository.findByIdForUpdate(plate.getId())).thenReturn(Optional.of(plate));
            when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(orderMapper.toResponse(any(Order.class))).thenReturn(OrderResponse.builder().build());
            orderService.createOrder(request, buyer.getId());
            ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
            verify(orderRepository).save(captor.capture());
            Order persisted = captor.getValue();
            assertEquals(2, persisted.getItems().size());
            assertAmount("41.00", persisted.getSubtotal());
            assertAmount("41.00", persisted.getTotal());
            assertNull(persisted.getNotes());
            assertEquals(7, mug.getStockQuantity());
            assertEquals(8, plate.getStockQuantity());
        }
        @Test
        @DisplayName("UNLIMITED products skip the stock check and keep their stock untouched")
        void unlimitedStockIsNotChecked() {
            User buyer = user(Role.BUYER);
            Product scarf = product("Scarf", "20.00", StockType.UNLIMITED, null, true);
            OrderRequest request = new OrderRequest(List.of(item(scarf, 100, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(scarf.getId())).thenReturn(Optional.of(scarf));
            when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(orderMapper.toResponse(any(Order.class))).thenReturn(OrderResponse.builder().build());
            orderService.createOrder(request, buyer.getId());
            ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
            verify(orderRepository).save(captor.capture());
            assertAmount("2000.00", captor.getValue().getTotal());
            assertNull(scarf.getStockQuantity());
        }
        @Test
        @DisplayName("MADE_TO_ORDER products can be ordered without stock")
        void madeToOrderHasNoStock() {
            User buyer = user(Role.BUYER);
            Product quilt = product("Quilt", "50.00", StockType.MADE_TO_ORDER, null, true);
            OrderRequest request = new OrderRequest(List.of(item(quilt, 3, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(quilt.getId())).thenReturn(Optional.of(quilt));
            when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(orderMapper.toResponse(any(Order.class))).thenReturn(OrderResponse.builder().build());
            orderService.createOrder(request, buyer.getId());
            assertNull(quilt.getStockQuantity());
        }
        @Test
        @DisplayName("ordering exactly the available stock is allowed and leaves zero")
        void exactStockIsAllowed() {
            User buyer = user(Role.BUYER);
            Product vase = product("Vase", "40.00", StockType.AVAILABLE, 2, true);
            OrderRequest request = new OrderRequest(List.of(item(vase, 2, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(vase.getId())).thenReturn(Optional.of(vase));
            when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(orderMapper.toResponse(any(Order.class))).thenReturn(OrderResponse.builder().build());
            orderService.createOrder(request, buyer.getId());
            assertEquals(0, vase.getStockQuantity());
        }
        @Test
        @DisplayName("404 – unknown user: nothing else is touched")
        void userNotFound() {
            UUID missingUser = UUID.randomUUID();
            OrderRequest.OrderItemRequest line = new OrderRequest.OrderItemRequest(UUID.randomUUID(), 1, null);
            OrderRequest request = new OrderRequest(List.of(line), "Address", null);
            when(userRepository.findById(missingUser)).thenReturn(Optional.empty());
            assertArtelierOn(() -> orderService.createOrder(request, missingUser),
                    HttpStatus.NOT_FOUND, "User not found");
            verifyNoInteractions(productRepository, orderRepository, orderMapper);
        }
        @Test
        @DisplayName("404 – unknown product: the order is not saved")
        void productNotFound() {
            User buyer = user(Role.BUYER);
            UUID missingId = UUID.randomUUID();
            OrderRequest.OrderItemRequest line = new OrderRequest.OrderItemRequest(missingId, 1, null);
            OrderRequest request = new OrderRequest(List.of(line), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(missingId)).thenReturn(Optional.empty());
            assertNotFound("Product not found",
                    () -> orderService.createOrder(request, buyer.getId()));
            verify(orderRepository, never()).save(any(Order.class));
            verify(orderMapper, never()).toResponse(any(Order.class));
        }
        @Test
        @DisplayName("400 – inactive product is rejected")
        void inactiveProduct() {
            User buyer = user(Role.BUYER);
            Product retired = product("Retired Bowl", "15.00", StockType.AVAILABLE, 5, false);
            OrderRequest request = new OrderRequest(List.of(item(retired, 1, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(retired.getId())).thenReturn(Optional.of(retired));
            assertArtelierOn(() -> orderService.createOrder(request, buyer.getId()),
                    HttpStatus.BAD_REQUEST, "Product is not available");
            verify(orderRepository, never()).save(any(Order.class));
            verify(orderMapper, never()).toResponse(any(Order.class));
        }
        @Test
        @DisplayName("400 – not enough stock: message reports product and available units, nothing saved")
        void insufficientStock() {
            User buyer = user(Role.BUYER);
            Product mug = product("Ceramic Mug", "29.99", StockType.AVAILABLE, 1, true);
            OrderRequest request = new OrderRequest(List.of(item(mug, 2, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(mug.getId())).thenReturn(Optional.of(mug));
            assertArtelierOn(() -> orderService.createOrder(request, buyer.getId()),
                    HttpStatus.BAD_REQUEST,
                    "Insufficient stock for product: Ceramic Mug (available: 1)");
            assertEquals(1, mug.getStockQuantity());
            verify(orderRepository, never()).save(any(Order.class));
            verify(orderMapper, never()).toResponse(any(Order.class));
        }
        @Test
        @DisplayName("400 – tracked stock with null quantity counts as zero available")
        void nullStockCountsAsZero() {
            User buyer = user(Role.BUYER);
            Product mug = product("Ceramic Mug", "29.99", StockType.AVAILABLE, null, true);
            OrderRequest request = new OrderRequest(List.of(item(mug, 1, null)), "Address", null);
            givenUser(buyer);
            when(productRepository.findByIdForUpdate(mug.getId())).thenReturn(Optional.of(mug));
            assertArtelierOn(() -> orderService.createOrder(request, buyer.getId()),
                    HttpStatus.BAD_REQUEST,
                    "Insufficient stock for product: Ceramic Mug (available: 0)");
            verify(orderRepository, never()).save(any(Order.class));
        }
        @ParameterizedTest(name = "account {0}")
        @EnumSource(value = UserStatus.class, names = {"PENDING_VERIFICATION", "SUSPENDED"})
        @DisplayName("403 – only ACTIVE accounts can place orders")
        void onlyActiveAccountsCanOrder(UserStatus status) {
            User buyer = user(Role.BUYER);
            buyer.setStatus(status);
            OrderRequest.OrderItemRequest line = new OrderRequest.OrderItemRequest(UUID.randomUUID(), 1, null);
            OrderRequest request = new OrderRequest(List.of(line), "Address", null);
            givenUser(buyer);
            assertArtelierOn(() -> orderService.createOrder(request, buyer.getId()),
                    HttpStatus.FORBIDDEN, "Only active accounts can place orders");
            verifyNoInteractions(productRepository, orderRepository, orderMapper);
        }
    }
    @Nested
    @DisplayName("getMyOrders(userId)")
    class GetMyOrders {
        @Test
        @DisplayName("maps the user's orders keeping the repository order")
        void mapsInOrder() {
            User buyer = user(Role.BUYER);
            Order newer = order(buyer, OrderStatus.PAID);
            Order older = order(buyer, OrderStatus.PENDING_PAYMENT);
            OrderResponse newerResponse = responseOf(newer);
            OrderResponse olderResponse = responseOf(older);
            when(orderRepository.findByUserIdOrderByCreatedAtDesc(buyer.getId())).thenReturn(List.of(newer, older));
            when(orderMapper.toResponse(newer)).thenReturn(newerResponse);
            when(orderMapper.toResponse(older)).thenReturn(olderResponse);
            assertEquals(List.of(newerResponse, olderResponse), orderService.getMyOrders(buyer.getId()));
        }
        @Test
        @DisplayName("returns an empty list when the user has no orders")
        void noOrders() {
            UUID randomUserId = UUID.randomUUID();
            when(orderRepository.findByUserIdOrderByCreatedAtDesc(randomUserId)).thenReturn(List.of());
            assertTrue(orderService.getMyOrders(randomUserId).isEmpty());
            verifyNoInteractions(orderMapper);
        }
    }
    @Nested
    @DisplayName("getAllOrders(status, pageable, requester)")
    class GetAllOrders {
        private final Pageable pageable = PageRequest.of(0, 10);
        private void assertSingleMappedPage(Page<OrderResponse> result, OrderResponse expected) {
            assertEquals(List.of(expected), result.getContent());
            assertEquals(1, result.getTotalElements());
        }
        @Test
        @DisplayName("ADMIN without status filter lists every order")
        void adminNoStatus() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            OrderResponse response = responseOf(order);
            when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));
            when(orderMapper.toResponse(order)).thenReturn(response);
            Page<OrderResponse> result = orderService.getAllOrders(null, pageable, user(Role.ADMIN));
            assertSingleMappedPage(result, response);
            verify(orderRepository).findAll(pageable);
            verifyNoMoreInteractions(orderRepository);
        }
        @Test
        @DisplayName("ADMIN with status filter lists every order in that status")
        void adminWithStatus() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            OrderResponse response = responseOf(order);
            when(orderRepository.findByStatus(OrderStatus.PAID, pageable))
                    .thenReturn(new PageImpl<>(List.of(order), pageable, 1));
            when(orderMapper.toResponse(order)).thenReturn(response);
            Page<OrderResponse> result = orderService.getAllOrders(OrderStatus.PAID, pageable, user(Role.ADMIN));
            assertSingleMappedPage(result, response);
            verify(orderRepository).findByStatus(OrderStatus.PAID, pageable);
            verifyNoMoreInteractions(orderRepository);
        }
        @Test
        @DisplayName("BUYER without status filter only lists their own orders")
        void buyerNoStatus() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PENDING_PAYMENT);
            OrderResponse response = responseOf(order);
            when(orderRepository.findByUser(buyer, pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));
            when(orderMapper.toResponse(order)).thenReturn(response);
            Page<OrderResponse> result = orderService.getAllOrders(null, pageable, buyer);
            assertSingleMappedPage(result, response);
            verify(orderRepository).findByUser(buyer, pageable);
            verifyNoMoreInteractions(orderRepository);
        }
        @Test
        @DisplayName("BUYER with status filter only lists their own orders in that status")
        void buyerWithStatus() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.SHIPPED);
            OrderResponse response = responseOf(order);
            when(orderRepository.findByUserAndStatus(buyer, OrderStatus.SHIPPED, pageable))
                    .thenReturn(new PageImpl<>(List.of(order), pageable, 1));
            when(orderMapper.toResponse(order)).thenReturn(response);
            Page<OrderResponse> result = orderService.getAllOrders(OrderStatus.SHIPPED, pageable, buyer);
            assertSingleMappedPage(result, response);
            verify(orderRepository).findByUserAndStatus(buyer, OrderStatus.SHIPPED, pageable);
            verifyNoMoreInteractions(orderRepository);
        }
        @Test
        @DisplayName("empty page is returned as an empty page")
        void emptyPage() {
            when(orderRepository.findAll(pageable)).thenReturn(Page.empty(pageable));
            Page<OrderResponse> result = orderService.getAllOrders(null, pageable, user(Role.ADMIN));
            assertTrue(result.isEmpty());
            verifyNoInteractions(orderMapper);
        }
    }
    @Nested
    @DisplayName("updateOrderStatus(orderId, newStatus, requester)")
    class UpdateOrderStatus {
        @Test
        @DisplayName("404 – unknown order")
        void orderNotFound() {
            UUID orderId = UUID.randomUUID();
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());
            assertNotFound("Order not found",
                    () -> orderService.updateOrderStatus(orderId, OrderStatus.SHIPPED, user(Role.ADMIN)));
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("ADMIN ships a PAID order")
        void adminShipsPaidOrder() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            OrderResponse response = responseOf(order);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            when(orderRepository.save(order)).thenReturn(order);
            when(orderMapper.toResponse(order)).thenReturn(response);
            OrderResponse result = orderService.updateOrderStatus(order.getId(), OrderStatus.SHIPPED, user(Role.ADMIN));
            assertSame(response, result);
            assertEquals(OrderStatus.SHIPPED, order.getStatus());
        }
        @Test
        @DisplayName("400 – ADMIN can only move orders to SHIPPED")
        void adminOnlyShipped() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.updateOrderStatus(order.getId(), OrderStatus.CANCELLED, user(Role.ADMIN)),
                    HttpStatus.BAD_REQUEST, "Admin can only transition orders to SHIPPED");
            assertEquals(OrderStatus.PAID, order.getStatus());
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("400 – ADMIN cannot ship an order that is not PAID")
        void adminShipsNonPaidOrder() {
            Order order = order(user(Role.BUYER), OrderStatus.PENDING_PAYMENT);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.updateOrderStatus(order.getId(), OrderStatus.SHIPPED, user(Role.ADMIN)),
                    HttpStatus.BAD_REQUEST,
                    "Order must be in PAID status to be shipped, current status: PENDING_PAYMENT");
            assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("BUYER cancels their own order while pending payment")
        void buyerCancelsOwnOrder() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PENDING_PAYMENT);
            OrderResponse response = responseOf(order);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            when(orderCancellationService.cancelIfPending(order.getId())).thenReturn(true);
            when(orderMapper.toResponse(order)).thenReturn(response);
            OrderResponse result = orderService.updateOrderStatus(order.getId(), OrderStatus.CANCELLED, buyer);
            assertSame(response, result);
            verify(orderCancellationService).cancelIfPending(order.getId());
            verify(orderRepository, never()).save(any(Order.class));
        }
        @Test
        @DisplayName("400 – the order stopped being pending while the BUYER was cancelling it")
        void buyerLosesCancellationRace() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PENDING_PAYMENT);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            when(orderCancellationService.cancelIfPending(order.getId())).thenReturn(false);
            assertArtelierOn(
                    () -> orderService.updateOrderStatus(order.getId(), OrderStatus.CANCELLED, buyer),
                    HttpStatus.BAD_REQUEST, "Order is no longer pending payment");
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("400 – BUYER can only cancel, never set another status")
        void buyerOnlyCancel() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PENDING_PAYMENT);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.updateOrderStatus(order.getId(), OrderStatus.PAID, buyer),
                    HttpStatus.BAD_REQUEST, "You can only cancel your order");
            assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("400 – BUYER cannot cancel an order that is no longer pending payment")
        void buyerCancelsNonPendingOrder() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PAID);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.updateOrderStatus(order.getId(), OrderStatus.CANCELLED, buyer),
                    HttpStatus.BAD_REQUEST,
                    "Order can only be cancelled when pending payment, current status: PAID");
            assertEquals(OrderStatus.PAID, order.getStatus());
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("403 – BUYER cannot cancel someone else's pending order")
        void buyerCancelsForeignOrder() {
            Order order = order(user(Role.BUYER), OrderStatus.PENDING_PAYMENT);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.updateOrderStatus(order.getId(), OrderStatus.CANCELLED, user(Role.BUYER)),
                    HttpStatus.FORBIDDEN, "Access denied to this order");
            assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
            verifyNoInteractions(orderMapper);
        }
    }
    @Nested
    @DisplayName("updateOrderStatusInternal(orderId, newStatus)")
    class UpdateOrderStatusInternal {
        @Test
        @DisplayName("404 – unknown order")
        void orderNotFound() {
            UUID orderId = UUID.randomUUID();
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());
            assertNotFound("Order not found",
                    () -> orderService.updateOrderStatusInternal(orderId, OrderStatus.PAID));
            verify(orderRepository, never()).save(any(Order.class));
        }
        @Test
        @DisplayName("400 – a cancelled order cannot be modified")
        void cancelledOrderIsLocked() {
            Order order = order(user(Role.BUYER), OrderStatus.CANCELLED);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PAID),
                    HttpStatus.BAD_REQUEST, "Cannot modify a cancelled order");
            assertEquals(OrderStatus.CANCELLED, order.getStatus());
            verify(orderRepository, never()).save(any(Order.class));
        }
        @Test
        @DisplayName("updates the status and saves the order")
        void updatesAndSaves() {
            Order order = order(user(Role.BUYER), OrderStatus.PENDING_PAYMENT);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PAID);
            assertEquals(OrderStatus.PAID, order.getStatus());
            verify(orderRepository).save(order);
        }
    }
    @Nested
    @DisplayName("getOrderById(orderId, requester)")
    class GetOrderById {
        @Test
        @DisplayName("404 – unknown order")
        void orderNotFound() {
            UUID orderId = UUID.randomUUID();
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());
            assertNotFound("Order not found",
                    () -> orderService.getOrderById(orderId, user(Role.ADMIN)));
            verifyNoInteractions(orderMapper);
        }
        @Test
        @DisplayName("owner can read their own order")
        void ownerCanRead() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PAID);
            OrderResponse response = responseOf(order);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            when(orderMapper.toResponse(order)).thenReturn(response);
            assertSame(response, orderService.getOrderById(order.getId(), buyer));
        }
        @Test
        @DisplayName("ADMIN can read any order")
        void adminCanReadAny() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            OrderResponse response = responseOf(order);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            when(orderMapper.toResponse(order)).thenReturn(response);
            assertSame(response, orderService.getOrderById(order.getId(), user(Role.ADMIN)));
        }
        @Test
        @DisplayName("403 – another BUYER cannot read the order and it is never mapped")
        void otherBuyerDenied() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
            assertArtelierOn(
                    () -> orderService.getOrderById(order.getId(), user(Role.BUYER)),
                    HttpStatus.FORBIDDEN, "Access denied to this order");
            verifyNoInteractions(orderMapper);
        }
    }
}
