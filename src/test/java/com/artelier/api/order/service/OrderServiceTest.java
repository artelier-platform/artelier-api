package com.artelier.api.order.service;

import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;
import org.mockito.ArgumentMatchers;
import com.artelier.api.order.dto.response.AdminOrderResponse;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.order.dto.request.OrderRequest;
import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.OrderNotFoundException;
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
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.annotation.CacheEvict;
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
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OrderServiceImpl}: order creation with stock control,
 * role scoped queries, status transitions and pending order cancellation.
 *
 * <p>Creation mappers delegate to the real MapStruct implementations, so the
 * persisted entities can be asserted field by field.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OrderServiceImpl")
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderMapper orderMapper;
    @Mock private OrderItemMapper orderItemMapper;
    @Mock private UserRepository userRepository;
    @Mock private ProductRepository productRepository;

    private final OrderMapper realOrderMapper = Mappers.getMapper(OrderMapper.class);
    private final OrderItemMapper realOrderItemMapper = Mappers.getMapper(OrderItemMapper.class);

    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderServiceImpl(
                orderRepository, orderItemMapper, orderMapper, userRepository, productRepository);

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

    // --------------------------------------------------
    // createOrder
    // --------------------------------------------------

    @Nested
    @DisplayName("createOrder(request, userId)")
    class CreateOrder {

        @Test
        @DisplayName("creates a PENDING_PAYMENT order with items, totals and decremented stock")
        void createsOrder() {
            User buyer = givenUser(user(Role.BUYER));
            Product mug = givenProduct(product("29.99", StockType.AVAILABLE, 5));
            String notes = RandomData.text();
            String address = RandomData.text();
            String itemNotes = RandomData.text();
            OrderRequest request = new OrderRequest(List.of(item(mug, 2, itemNotes)), address, notes);
            OrderResponse expected = givenSavedResponse();

            OrderResponse result = orderService.createOrder(request, buyer.getId());

            assertSame(expected, result);
            Order persisted = capturePersisted();
            assertSame(buyer, persisted.getUser());
            assertEquals(OrderStatus.PENDING_PAYMENT, persisted.getStatus());
            assertEquals(buyer.getPrimaryEmail().orElseThrow(), persisted.getCustomerEmail());
            assertEquals(address, persisted.getShippingAddress());
            assertEquals(notes, persisted.getNotes());
            assertAmount("59.98", persisted.getSubtotal());
            assertAmount("59.98", persisted.getTotal());
            assertEquals(1, persisted.getItems().size());
            OrderItem persistedItem = persisted.getItems().getFirst();
            assertSame(persisted, persistedItem.getOrder());
            assertSame(mug, persistedItem.getProduct());
            assertEquals(2, persistedItem.getQuantity());
            assertAmount("29.99", persistedItem.getUnitPrice());
            assertEquals(itemNotes, persistedItem.getCustomNotes());
            assertEquals(3, mug.getStockQuantity());
            verify(productRepository).save(mug);
        }

        @Test
        @DisplayName("sums every line into subtotal and total")
        void sumsMultipleItems() {
            User buyer = givenUser(user(Role.BUYER));
            Product mug = givenProduct(product("10.00", StockType.AVAILABLE, 10));
            Product plate = givenProduct(product("5.50", StockType.AVAILABLE, 10));
            OrderRequest request = request(item(mug, 3, null), item(plate, 2, null));
            givenSavedResponse();

            orderService.createOrder(request, buyer.getId());

            Order persisted = capturePersisted();
            assertEquals(2, persisted.getItems().size());
            assertAmount("41.00", persisted.getSubtotal());
            assertAmount("41.00", persisted.getTotal());
            assertEquals(7, mug.getStockQuantity());
            assertEquals(8, plate.getStockQuantity());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = StockType.class, mode = EnumSource.Mode.EXCLUDE, names = "AVAILABLE")
        @DisplayName("untracked stock types are neither checked nor decremented")
        void untrackedStock(StockType stockType) {
            User buyer = givenUser(user(Role.BUYER));
            Product product = givenProduct(product("20.00", stockType, null));
            givenSavedResponse();

            orderService.createOrder(request(item(product, 100, null)), buyer.getId());

            assertAmount("2000.00", capturePersisted().getTotal());
            assertNull(product.getStockQuantity());
            verify(productRepository, never()).save(any(Product.class));
        }

        @Test
        @DisplayName("ordering exactly the available stock leaves zero")
        void exactStockIsAllowed() {
            User buyer = givenUser(user(Role.BUYER));
            int quantity = RandomData.quantity();
            Product vase = givenProduct(product(RandomData.price(), StockType.AVAILABLE, quantity));
            givenSavedResponse();

            orderService.createOrder(request(item(vase, quantity, null)), buyer.getId());

            assertEquals(0, vase.getStockQuantity());
        }

        @Test
        @DisplayName("locks each product once, in ascending id order")
        void locksInIdOrder() {
            User buyer = givenUser(user(Role.BUYER));
            Product low = product(RandomData.price(), StockType.AVAILABLE, 100);
            Product high = product(RandomData.price(), StockType.AVAILABLE, 100);
            low.setId(new UUID(0L, RandomData.quantity()));
            high.setId(new UUID(1L, RandomData.quantity()));
            givenProduct(low);
            givenProduct(high);
            givenSavedResponse();

            orderService.createOrder(
                    request(item(high, 1, null), item(low, 1, null), item(high, 1, null)), buyer.getId());

            InOrder locks = inOrder(productRepository);
            locks.verify(productRepository).findByIdForUpdate(low.getId());
            locks.verify(productRepository).findByIdForUpdate(high.getId());
        }

        @Test
        @DisplayName("400 - repeated lines of one product share its stock")
        void repeatedLinesShareStock() {
            User buyer = givenUser(user(Role.BUYER));
            Product mug = givenProduct(product(RandomData.price(), StockType.AVAILABLE, 3));
            OrderRequest request = request(item(mug, 2, null), item(mug, 2, null));
            UUID buyerId = buyer.getId();

            assertArtelier(HttpStatus.BAD_REQUEST, insufficientStockMessage(mug, 1),
                    () -> orderService.createOrder(request, buyerId));

            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("404 - unknown user, nothing else is touched")
        void userNotFound() {
            UUID missingUser = UUID.randomUUID();
            OrderRequest request = anyProductRequest();
            when(userRepository.findById(missingUser)).thenReturn(Optional.empty());

            assertArtelier(HttpStatus.NOT_FOUND, "User not found",
                    () -> orderService.createOrder(request, missingUser));

            verifyNoInteractions(productRepository, orderRepository, orderMapper);
        }

        @ParameterizedTest(name = "account {0}")
        @EnumSource(value = UserStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
        @DisplayName("403 - only active accounts can place orders")
        void onlyActiveAccountsCanOrder(UserStatus status) {
            User buyer = givenUser(user(Role.BUYER));
            buyer.setStatus(status);
            OrderRequest request = anyProductRequest();
            UUID buyerId = buyer.getId();

            assertArtelier(HttpStatus.FORBIDDEN, "Only active accounts can place orders",
                    () -> orderService.createOrder(request, buyerId));

            verifyNoInteractions(productRepository, orderRepository, orderMapper);
        }

        @Test
        @DisplayName("400 - user without primary email")
        void userWithoutPrimaryEmail() {
            User buyer = givenUser(user(Role.BUYER));
            buyer.getEmails().clear();
            OrderRequest request = anyProductRequest();
            UUID buyerId = buyer.getId();

            assertArtelier(HttpStatus.BAD_REQUEST, "User has no primary email",
                    () -> orderService.createOrder(request, buyerId));

            verifyNoInteractions(productRepository, orderRepository, orderMapper);
        }

        @Test
        @DisplayName("404 - unknown product, the order is not saved")
        void productNotFound() {
            User buyer = givenUser(user(Role.BUYER));
            UUID missingId = UUID.randomUUID();
            OrderRequest request = request(new OrderRequest.OrderItemRequest(missingId, 1, null));
            UUID buyerId = buyer.getId();
            when(productRepository.findByIdForUpdate(missingId)).thenReturn(Optional.empty());

            assertArtelier(HttpStatus.NOT_FOUND, "Product not found: " + missingId,
                    () -> orderService.createOrder(request, buyerId));

            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("400 - inactive product is rejected")
        void inactiveProduct() {
            User buyer = givenUser(user(Role.BUYER));
            Product retired = product(RandomData.price(), StockType.AVAILABLE, 5);
            retired.setIsActive(false);
            givenProduct(retired);
            OrderRequest request = request(item(retired, 1, null));
            UUID buyerId = buyer.getId();

            assertArtelier(HttpStatus.BAD_REQUEST, "Product is not available",
                    () -> orderService.createOrder(request, buyerId));

            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("400 - not enough stock, message reports product and available units")
        void insufficientStock() {
            User buyer = givenUser(user(Role.BUYER));
            Product mug = givenProduct(product(RandomData.price(), StockType.AVAILABLE, 1));
            OrderRequest request = request(item(mug, 2, null));
            UUID buyerId = buyer.getId();

            assertArtelier(HttpStatus.BAD_REQUEST, insufficientStockMessage(mug, 1),
                    () -> orderService.createOrder(request, buyerId));

            assertEquals(1, mug.getStockQuantity());
            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("400 - tracked stock with null quantity counts as zero")
        void nullStockCountsAsZero() {
            User buyer = givenUser(user(Role.BUYER));
            Product mug = givenProduct(product(RandomData.price(), StockType.AVAILABLE, null));
            OrderRequest request = request(item(mug, 1, null));
            UUID buyerId = buyer.getId();

            assertArtelier(HttpStatus.BAD_REQUEST, insufficientStockMessage(mug, 0),
                    () -> orderService.createOrder(request, buyerId));

            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("an unexpected persistence failure is propagated untouched")
        void persistenceFailurePropagates() {
            User buyer = givenUser(user(Role.BUYER));
            Product mug = givenProduct(product(RandomData.price(), StockType.AVAILABLE, 5));
            OrderRequest request = request(item(mug, 1, null));
            UUID buyerId = buyer.getId();
            RuntimeException failure = new IllegalStateException(RandomData.text());
            when(orderRepository.save(any(Order.class))).thenThrow(failure);

            RuntimeException thrown = assertThrows(IllegalStateException.class,
                    () -> orderService.createOrder(request, buyerId));

            assertSame(failure, thrown);
        }
    }

    // --------------------------------------------------
    // Queries
    // --------------------------------------------------

    @Nested
    @DisplayName("getMyOrders(userId)")
    class GetMyOrders {

        @Test
        @DisplayName("maps the user's orders keeping the repository order")
        void mapsInOrder() {
            User buyer = user(Role.BUYER);
            Order newer = order(buyer, OrderStatus.PAID);
            Order older = order(buyer, OrderStatus.PENDING_PAYMENT);
            OrderResponse newerResponse = givenResponse(newer);
            OrderResponse olderResponse = givenResponse(older);
            when(orderRepository.findByUserIdOrderByCreatedAtDesc(buyer.getId()))
                    .thenReturn(List.of(newer, older));

            assertEquals(List.of(newerResponse, olderResponse), orderService.getMyOrders(buyer.getId()));
        }

        @Test
        @DisplayName("returns an empty list when the user has no orders")
        void noOrders() {
            UUID userId = UUID.randomUUID();
            when(orderRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of());

            assertTrue(orderService.getMyOrders(userId).isEmpty());

            verifyNoInteractions(orderMapper);
        }
    }

    @Nested
    @DisplayName("getAllOrders(status, pageable, requester)")
    class GetAllOrders {

        private final Pageable pageable = PageRequest.of(0, RandomData.intBetween(5, 50));

        @Test
        @DisplayName("admin without filter lists every order")
        void adminNoStatus() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            OrderResponse response = givenResponse(order);
            when(orderRepository.findAll(pageable)).thenReturn(pageOf(order));

            Page<OrderResponse> result = orderService.getAllOrders(null, pageable, user(Role.ADMIN));

            assertSingleMappedPage(result, response);
            verify(orderRepository).findAll(pageable);
            verifyNoMoreInteractions(orderRepository);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OrderStatus.class)
        @DisplayName("admin with filter lists every order in that status")
        void adminWithStatus(OrderStatus status) {
            Order order = order(user(Role.BUYER), status);
            OrderResponse response = givenResponse(order);
            when(orderRepository.findByStatus(status, pageable)).thenReturn(pageOf(order));

            Page<OrderResponse> result = orderService.getAllOrders(status, pageable, user(Role.ADMIN));

            assertSingleMappedPage(result, response);
            verifyNoMoreInteractions(orderRepository);
        }

        @Test
        @DisplayName("buyer without filter only lists own orders")
        void buyerNoStatus() {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, OrderStatus.PENDING_PAYMENT);
            OrderResponse response = givenResponse(order);
            when(orderRepository.findByUser(buyer, pageable)).thenReturn(pageOf(order));

            Page<OrderResponse> result = orderService.getAllOrders(null, pageable, buyer);

            assertSingleMappedPage(result, response);
            verify(orderRepository).findByUser(buyer, pageable);
            verifyNoMoreInteractions(orderRepository);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OrderStatus.class)
        @DisplayName("buyer with filter only lists own orders in that status")
        void buyerWithStatus(OrderStatus status) {
            User buyer = user(Role.BUYER);
            Order order = order(buyer, status);
            OrderResponse response = givenResponse(order);
            when(orderRepository.findByUserAndStatus(buyer, status, pageable)).thenReturn(pageOf(order));

            Page<OrderResponse> result = orderService.getAllOrders(status, pageable, buyer);

            assertSingleMappedPage(result, response);
            verifyNoMoreInteractions(orderRepository);
        }

        @Test
        @DisplayName("an empty page stays empty")
        void emptyPage() {
            when(orderRepository.findAll(pageable)).thenReturn(Page.empty(pageable));

            assertTrue(orderService.getAllOrders(null, pageable, user(Role.ADMIN)).isEmpty());

            verifyNoInteractions(orderMapper);
        }

        private Page<Order> pageOf(Order order) {
            return new PageImpl<>(List.of(order), pageable, 1);
        }

        private void assertSingleMappedPage(Page<OrderResponse> result, OrderResponse expected) {
            assertEquals(List.of(expected), result.getContent());
            assertEquals(1, result.getTotalElements());
        }
    }

    @Nested
    @DisplayName("getOrderById(orderId, requester)")
    class GetOrderById {

        @Test
        @DisplayName("404 - unknown order")
        void orderNotFound() {
            UUID orderId = UUID.randomUUID();
            User admin = user(Role.ADMIN);
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

            assertThrows(OrderNotFoundException.class, () -> orderService.getOrderById(orderId, admin));

            verifyNoInteractions(orderMapper);
        }

        @Test
        @DisplayName("the owner can read the order")
        void ownerCanRead() {
            User buyer = user(Role.BUYER);
            Order order = givenOrder(order(buyer, OrderStatus.PAID));
            OrderResponse response = givenResponse(order);

            assertSame(response, orderService.getOrderById(order.getId(), buyer));
        }

        @Test
        @DisplayName("admin can read any order")
        void adminCanReadAny() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PAID));
            OrderResponse response = givenResponse(order);

            assertSame(response, orderService.getOrderById(order.getId(), user(Role.ADMIN)));
        }

        @Test
        @DisplayName("403 - another buyer cannot read the order and it is never mapped")
        void otherBuyerDenied() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PAID));
            User intruder = user(Role.BUYER);
            UUID orderId = order.getId();

            assertArtelier(HttpStatus.FORBIDDEN, "Access denied to this order",
                    () -> orderService.getOrderById(orderId, intruder));

            verifyNoInteractions(orderMapper);
        }
    }

    // --------------------------------------------------
    // Status changes
    // --------------------------------------------------

    @Nested
    @DisplayName("updateOrderStatus(orderId, newStatus, requester)")
    class UpdateOrderStatus {

        @Test
        @DisplayName("404 - unknown order")
        void orderNotFound() {
            UUID orderId = UUID.randomUUID();
            User admin = user(Role.ADMIN);
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

            assertThrows(OrderNotFoundException.class,
                    () -> orderService.updateOrderStatus(orderId, OrderStatus.SHIPPED, admin));

            verifyNoInteractions(orderMapper);
        }

        @Test
        @DisplayName("admin ships a paid order")
        void adminShipsPaidOrder() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PAID));
            OrderResponse response = givenResponse(order);
            when(orderRepository.save(order)).thenReturn(order);

            OrderResponse result = orderService.updateOrderStatus(
                    order.getId(), OrderStatus.SHIPPED, user(Role.ADMIN));

            assertSame(response, result);
            assertEquals(OrderStatus.SHIPPED, order.getStatus());
        }

        @ParameterizedTest(name = "target {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "SHIPPED")
        @DisplayName("400 - admin can only move orders to SHIPPED")
        void adminOnlyShipped(OrderStatus target) {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PAID));

            assertRejected(order, target, user(Role.ADMIN), HttpStatus.BAD_REQUEST,
                    "Admin can only transition orders to SHIPPED");
        }

        @ParameterizedTest(name = "current {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PAID")
        @DisplayName("400 - admin cannot ship an order that is not paid")
        void adminShipsNonPaidOrder(OrderStatus current) {
            Order order = givenOrder(order(user(Role.BUYER), current));

            assertRejected(order, OrderStatus.SHIPPED, user(Role.ADMIN), HttpStatus.BAD_REQUEST,
                    "Order must be in PAID status to be shipped, current status: " + current);
        }

        @ParameterizedTest(name = "target {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "CANCELLED")
        @DisplayName("400 - buyer can only cancel")
        void buyerOnlyCancel(OrderStatus target) {
            User buyer = user(Role.BUYER);
            Order order = givenOrder(order(buyer, OrderStatus.PENDING_PAYMENT));

            assertRejected(order, target, buyer, HttpStatus.BAD_REQUEST, "You can only cancel your order");
        }

        @ParameterizedTest(name = "current {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING_PAYMENT")
        @DisplayName("400 - buyer cannot cancel an order that is not pending payment")
        void buyerCancelsNonPendingOrder(OrderStatus current) {
            User buyer = user(Role.BUYER);
            Order order = givenOrder(order(buyer, current));

            assertRejected(order, OrderStatus.CANCELLED, buyer, HttpStatus.BAD_REQUEST,
                    "Order can only be cancelled when pending payment, current status: " + current);
        }

        @Test
        @DisplayName("403 - buyer cannot cancel someone else's order")
        void buyerCancelsForeignOrder() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PENDING_PAYMENT));

            assertRejected(order, OrderStatus.CANCELLED, user(Role.BUYER), HttpStatus.FORBIDDEN,
                    "Access denied to this order");
        }

        @Test
        @DisplayName("buyer cancels own pending order and the stock is restored")
        void buyerCancelsOwnOrder() {
            User buyer = user(Role.BUYER);
            Order order = givenOrder(order(buyer, OrderStatus.PENDING_PAYMENT));
            UUID productId = UUID.randomUUID();
            int quantity = RandomData.quantity();
            order.setItems(new ArrayList<>(List.of(cancellableItem(productId, quantity))));
            OrderResponse response = givenResponse(order);
            when(orderRepository.cancelIfPending(order.getId())).thenReturn(1);

            OrderResponse result = orderService.updateOrderStatus(order.getId(), OrderStatus.CANCELLED, buyer);

            assertSame(response, result);
            verify(productRepository).restoreStock(productId, quantity);
            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("400 - the order stopped being pending while it was being cancelled")
        void buyerLosesCancellationRace() {
            User buyer = user(Role.BUYER);
            Order order = givenOrder(order(buyer, OrderStatus.PENDING_PAYMENT));
            UUID orderId = order.getId();
            when(orderRepository.cancelIfPending(orderId)).thenReturn(0);

            assertArtelier(HttpStatus.BAD_REQUEST, "Order is no longer pending payment",
                    () -> orderService.updateOrderStatus(orderId, OrderStatus.CANCELLED, buyer));

            verifyNoInteractions(orderMapper, productRepository);
        }
    }

    @Nested
    @DisplayName("updateOrderStatusInternal(orderId, newStatus)")
    class UpdateOrderStatusInternal {

        @Test
        @DisplayName("404 - unknown order")
        void orderNotFound() {
            UUID orderId = UUID.randomUUID();
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

            assertThrows(OrderNotFoundException.class,
                    () -> orderService.updateOrderStatusInternal(orderId, OrderStatus.PAID));

            verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        @DisplayName("400 - a cancelled order cannot be modified")
        void cancelledOrderIsLocked() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.CANCELLED));
            UUID orderId = order.getId();

            assertArtelier(HttpStatus.BAD_REQUEST, "Cannot modify a cancelled order",
                    () -> orderService.updateOrderStatusInternal(orderId, OrderStatus.PAID));

            assertEquals(OrderStatus.CANCELLED, order.getStatus());
            verify(orderRepository, never()).save(any(Order.class));
        }

        @ParameterizedTest(name = "from {0}")
        @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "CANCELLED")
        @DisplayName("updates the status and saves the order")
        void updatesAndSaves(OrderStatus current) {
            Order order = givenOrder(order(user(Role.BUYER), current));

            orderService.updateOrderStatusInternal(order.getId(), OrderStatus.PAID);

            assertEquals(OrderStatus.PAID, order.getStatus());
            verify(orderRepository).save(order);
        }
    }

    // --------------------------------------------------
    // cancelIfPending
    // --------------------------------------------------

    @Nested
    @DisplayName("cancelIfPending(orderId)")
    class CancelIfPending {

        @Test
        @DisplayName("cancels a pending order and restores the stock of every item")
        void cancelsAndRestoresStock() {
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            int firstQuantity = RandomData.quantity();
            int secondQuantity = RandomData.quantity();
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.CANCELLED));
            order.setItems(new ArrayList<>(List.of(
                    cancellableItem(firstId, firstQuantity), cancellableItem(secondId, secondQuantity))));
            when(orderRepository.cancelIfPending(order.getId())).thenReturn(1);

            assertTrue(orderService.cancelIfPending(order.getId()));

            verify(productRepository).restoreStock(firstId, firstQuantity);
            verify(productRepository).restoreStock(secondId, secondQuantity);
        }

        @Test
        @DisplayName("an order that is no longer pending keeps its stock untouched")
        void doesNothingWhenNotPending() {
            UUID orderId = UUID.randomUUID();
            when(orderRepository.cancelIfPending(orderId)).thenReturn(0);

            assertFalse(orderService.cancelIfPending(orderId));

            verifyNoInteractions(productRepository);
        }

        @Test
        @DisplayName("404 - the cancelled order cannot be read")
        void failsWhenOrderIsMissing() {
            UUID orderId = UUID.randomUUID();
            when(orderRepository.cancelIfPending(orderId)).thenReturn(1);
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

            assertThrows(OrderNotFoundException.class, () -> orderService.cancelIfPending(orderId));
        }
    }

    // --------------------------------------------------
    // Cache
    // --------------------------------------------------

    @Nested
    @DisplayName("products cache eviction")
    class CacheEviction {

        @Test
        @DisplayName("createOrder evicts it")
        void createOrder() throws NoSuchMethodException {
            assertEvictsProducts("createOrder", OrderRequest.class, UUID.class);
        }

        @Test
        @DisplayName("updateOrderStatus evicts it, since the internal cancellation skips the proxy")
        void updateOrderStatus() throws NoSuchMethodException {
            assertEvictsProducts("updateOrderStatus", UUID.class, OrderStatus.class, User.class);
        }

        @Test
        @DisplayName("cancelIfPending evicts it")
        void cancelIfPending() throws NoSuchMethodException {
            assertEvictsProducts("cancelIfPending", UUID.class);
        }

        private void assertEvictsProducts(String method, Class<?>... parameterTypes)
                throws NoSuchMethodException {
            CacheEvict eviction = OrderServiceImpl.class.getMethod(method, parameterTypes)
                    .getAnnotation(CacheEvict.class);

            assertNotNull(eviction);
            assertEquals("products", eviction.value()[0]);
            assertTrue(eviction.allEntries());
        }
    }

    // --------------------------------------------------
    // Fixtures and helpers
    // --------------------------------------------------

    private static User user(Role role) {
        String name = RandomData.text();
        UserEmail email = UserEmail.builder()
                .id(UUID.randomUUID())
                .email(name + "@example.com")
                .primary(true)
                .verified(true)
                .verifiedAt(Instant.now())
                .build();
        return User.builder()
                .id(UUID.randomUUID())
                .username(name)
                .role(role)
                .status(UserStatus.ACTIVE)
                .emails(new ArrayList<>(List.of(email)))
                .build();
    }

    private static Product product(String price, StockType stockType, Integer stock) {
        return Product.builder()
                .id(UUID.randomUUID())
                .name(RandomData.text())
                .price(new BigDecimal(price))
                .stockType(stockType)
                .stockQuantity(stock)
                .isActive(true)
                .build();
    }

    private static Order order(User owner, OrderStatus status) {
        return Order.builder()
                .id(UUID.randomUUID())
                .user(owner)
                .status(status)
                .build();
    }

    private static OrderRequest.OrderItemRequest item(Product product, int quantity, String notes) {
        return new OrderRequest.OrderItemRequest(product.getId(), quantity, notes);
    }

    private static OrderRequest request(OrderRequest.OrderItemRequest... items) {
        return new OrderRequest(List.of(items), RandomData.text(), null);
    }

    private static OrderRequest anyProductRequest() {
        return request(new OrderRequest.OrderItemRequest(UUID.randomUUID(), RandomData.quantity(), null));
    }

    private static OrderItem cancellableItem(UUID productId, int quantity) {
        Product product = mock(Product.class);
        when(product.getId()).thenReturn(productId);
        OrderItem item = mock(OrderItem.class);
        when(item.getProduct()).thenReturn(product);
        when(item.getQuantity()).thenReturn(quantity);
        return item;
    }

    private User givenUser(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        return user;
    }

    private Product givenProduct(Product product) {
        when(productRepository.findByIdForUpdate(product.getId())).thenReturn(Optional.of(product));
        return product;
    }

    private Order givenOrder(Order order) {
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        return order;
    }

    private OrderResponse givenResponse(Order order) {
        OrderResponse response = OrderResponse.builder().id(order.getId()).status(order.getStatus()).build();
        when(orderMapper.toResponse(order)).thenReturn(response);
        return response;
    }

    private OrderResponse givenSavedResponse() {
        OrderResponse response = OrderResponse.builder().id(UUID.randomUUID()).build();
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderMapper.toResponse(any(Order.class))).thenReturn(response);
        return response;
    }

    private Order capturePersisted() {
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());
        return captor.getValue();
    }

    private void assertRejected(Order order, OrderStatus target, User requester,
                                HttpStatus status, String message) {
        UUID orderId = order.getId();
        OrderStatus original = order.getStatus();

        assertArtelier(status, message,
                () -> orderService.updateOrderStatus(orderId, target, requester));

        assertEquals(original, order.getStatus());
        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(orderMapper, productRepository);
    }

    private static void assertArtelier(HttpStatus status, String message, Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(status, exception.getStatus());
        assertEquals(message, exception.getMessage());
    }

    private static String insufficientStockMessage(Product product, int available) {
        return "Insufficient stock for product: %s (available: %d)".formatted(product.getName(), available);
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }

    @Nested
    @DisplayName("administration")
    class Administration {

        @Test
        @DisplayName("listForAdmin loads the items of the page once and maps each order")
        void listsAndFetchesItems() {
            Order order = order(user(Role.BUYER), OrderStatus.PAID);
            AdminOrderResponse mapped = mock(AdminOrderResponse.class);
            when(orderRepository.findAll(ArgumentMatchers.<Specification<Order>>any(), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(order)));
            when(orderMapper.toAdminResponse(order)).thenReturn(mapped);

            Page<AdminOrderResponse> result = orderService.listForAdmin(
                    null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1), PageRequest.of(0, 20));

            assertEquals(List.of(mapped), result.getContent());
            verify(orderRepository).findWithItemsByIdIn(List.of(order.getId()));
        }

        @Test
        @DisplayName("listForAdmin rejects an inverted date range")
        void rejectsInvertedRange() {
            LocalDate from = LocalDate.of(2026, 2, 1);
            LocalDate to = LocalDate.of(2026, 1, 1);
            Pageable pageable = PageRequest.of(0, 20);

            assertThrows(ArtelierException.class,
                    () -> orderService.listForAdmin(null, null, from, to, pageable));
            verifyNoInteractions(orderRepository);
        }

        @Test
        @DisplayName("getForAdmin maps the order")
        void getsOne() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PAID));
            AdminOrderResponse mapped = mock(AdminOrderResponse.class);
            when(orderMapper.toAdminResponse(order)).thenReturn(mapped);

            assertEquals(mapped, orderService.getForAdmin(order.getId()));
        }

        @Test
        @DisplayName("ship saves the trimmed guide and the SHIPPED status")
        void ships() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PAID));
            when(orderRepository.save(order)).thenReturn(order);

            orderService.ship(order.getId(), " GU-1 ");

            assertEquals(OrderStatus.SHIPPED, order.getStatus());
            assertEquals("GU-1", order.getTrackingGuide());
        }

        @Test
        @DisplayName("ship rejects an order that is not paid")
        void rejectsUnpaid() {
            Order order = givenOrder(order(user(Role.BUYER), OrderStatus.PENDING_PAYMENT));
            UUID id = order.getId();

            assertThrows(ArtelierException.class, () -> orderService.ship(id, "GU-1"));
            verify(orderRepository, never()).save(any(Order.class));
        }
    }

    /** Random values for fixtures whose exact content is irrelevant to the test. */
    private static final class RandomData {

        private RandomData() {
        }

        static String text() {
            return "value-" + UUID.randomUUID();
        }

        static int intBetween(int min, int max) {
            return ThreadLocalRandom.current().nextInt(min, max + 1);
        }

        static int quantity() {
            return intBetween(1, 9);
        }

        static String price() {
            return BigDecimal.valueOf(intBetween(100, 100_000), 2).toPlainString();
        }
    }
}