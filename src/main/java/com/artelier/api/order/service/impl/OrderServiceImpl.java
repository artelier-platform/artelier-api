package com.artelier.api.order.service.impl;

import static com.artelier.api.shared.web.PageUtils.sanitize;
import java.util.Set;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.Instant;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Sort;
import com.artelier.api.shared.web.PageUtils;
import com.artelier.api.order.repository.OrderSpecs;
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
import com.artelier.api.order.service.OrderService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Default implementation of {@link OrderService} managing order creation,
 * queries, status transitions, and pending-order cancellation with stock
 * restoration.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OrderServiceImpl implements OrderService {

    /** Sortable by {@code createdAt}, {@code total} or {@code status}, newest first, up to 100 per page. */
    private static final PageUtils.PagePolicy ADMIN_PAGE_POLICY = new PageUtils.PagePolicy(
            Set.of("createdAt", "total", "status"),
            Sort.by(Sort.Direction.DESC, "createdAt"),
            100
    );

    /** Zone in which the administrator's date filters are interpreted. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");

    private final OrderRepository orderRepository;
    private final OrderItemMapper orderItemMapper;
    private final OrderMapper orderMapper;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;

    // -------------------------------------------------------------------------
    // Order creation
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    @CacheEvict(value = "products", allEntries = true)
    public OrderResponse createOrder(OrderRequest request, UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ArtelierException.notFound("User not found"));
        if (!user.isActive()) {
            throw ArtelierException.forbidden("Only active accounts can place orders");
        }
        String customerEmail = user.getPrimaryEmail()
                .orElseThrow(() -> ArtelierException.badRequest("User has no primary email"));

        Order order = orderMapper.toEntity(
                request,
                user,
                OrderStatus.PENDING_PAYMENT,
                customerEmail,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );

        List<OrderItem> items = new ArrayList<>(request.items().size());
        BigDecimal subtotal = BigDecimal.ZERO;
        Map<UUID, Product> products = lockProducts(request.items());

        for (OrderRequest.OrderItemRequest itemRequest : request.items()) {
            Product product = products.get(itemRequest.productId());
            if (!Boolean.TRUE.equals(product.getIsActive())) {
                throw ArtelierException.badRequest("Product is not available");
            }
            validateStock(product, itemRequest.quantity());
            decrementStock(product, itemRequest.quantity());

            OrderItem item = orderItemMapper.toEntity(
                    itemRequest,
                    order,
                    product,
                    product.getPrice()
            );
            items.add(item);
            subtotal = subtotal.add(product.getPrice()
                    .multiply(BigDecimal.valueOf(itemRequest.quantity())));
        }

        order.setItems(items);
        order.setSubtotal(subtotal);
        order.setTotal(subtotal);
        return orderMapper.toResponse(orderRepository.save(order));
    }

    // -------------------------------------------------------------------------
    // Queries
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public List<OrderResponse> getMyOrders(UUID userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(orderMapper::toResponse)
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> getAllOrders(OrderStatus status, Pageable pageable, User requester) {
        boolean isAdmin = requester.getRole() == Role.ADMIN;
        Page<Order> orders;
        if (isAdmin) {
            orders = status != null
                    ? orderRepository.findByStatus(status, pageable)
                    : orderRepository.findAll(pageable);
        } else {
            orders = status != null
                    ? orderRepository.findByUserAndStatus(requester, status, pageable)
                    : orderRepository.findByUser(requester, pageable);
        }
        return orders.map(orderMapper::toResponse);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderById(UUID orderId, User requester) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        boolean isAdmin = requester.getRole() == Role.ADMIN;
        if (!isAdmin && !order.getUser().getId().equals(requester.getId())) {
            throw ArtelierException.forbidden("Access denied to this order");
        }
        return orderMapper.toResponse(order);
    }

    // -------------------------------------------------------------------------
    // Administration
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Page<AdminOrderResponse> listForAdmin(String search, OrderStatus status, LocalDate from,
                                                 LocalDate to, Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ArtelierException.badRequest("'from' must not be after 'to'");
        }
        Instant start = from == null ? null : from.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant end = to == null ? null : to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();

        Specification<Order> spec = Specification
                .where(OrderSpecs.matches(search))
                .and(OrderSpecs.hasStatus(status))
                .and(OrderSpecs.createdFrom(start))
                .and(OrderSpecs.createdBefore(end));

        Page<Order> orders = orderRepository.findAll(spec, sanitize(pageable, ADMIN_PAGE_POLICY));
        if (orders.hasContent()) {
            // Initializes the items of the orders already in the persistence context
            orderRepository.findWithItemsByIdIn(orders.map(Order::getId).getContent());
        }
        return orders.map(orderMapper::toAdminResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminOrderResponse getForAdmin(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        return orderMapper.toAdminResponse(order);
    }

    @Override
    public AdminOrderResponse ship(UUID orderId, String trackingGuide) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        validateAdminTransition(order, OrderStatus.SHIPPED);

        order.setStatus(OrderStatus.SHIPPED);
        order.setTrackingGuide(trackingGuide.strip());
        return orderMapper.toAdminResponse(orderRepository.save(order));
    }

    // -------------------------------------------------------------------------
    // Status & cancellation
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    @CacheEvict(value = "products", allEntries = true)
    public OrderResponse updateOrderStatus(UUID orderId, OrderStatus newStatus, User requester) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        boolean isAdmin = requester.getRole() == Role.ADMIN;
        if (isAdmin) {
            validateAdminTransition(order, newStatus);
        } else {
            validateBuyerTransition(order, newStatus, requester);
        }
        if (newStatus == OrderStatus.CANCELLED) {
            return cancelAndReload(orderId);
        }
        order.setStatus(newStatus);
        return orderMapper.toResponse(orderRepository.save(order));
    }

    /** {@inheritDoc} */
    @Override
    public void updateOrderStatusInternal(UUID orderId, OrderStatus newStatus) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw ArtelierException.badRequest("Cannot modify a cancelled order");
        }
        order.setStatus(newStatus);
        orderRepository.save(order);
    }

    /**
     * Cancels a pending order and restores its items to inventory.
     *
     * @param orderId identifier of the order to cancel
     * @return {@code true} if the order was canceled and stock restored, or
     *         {@code false} if the order was no longer pending payment
     */
    @Override
    @CacheEvict(value = "products", allEntries = true)
    public boolean cancelIfPending(UUID orderId) {
        if (orderRepository.cancelIfPending(orderId) == 0) {
            return false;
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId));
        order.getItems().forEach(item ->
                productRepository.restoreStock(item.getProduct().getId(), item.getQuantity()));
        return true;
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    /**
     * Cancels a pending order and reloads the updated representation.
     */
    private OrderResponse cancelAndReload(UUID orderId) {
        if (!cancelIfPending(orderId)) {
            throw ArtelierException.badRequest("Order is no longer pending payment");
        }
        return orderMapper.toResponse(orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId)));
    }

    /**
     * Enforces allowed status transitions for administrators.
     */
    private void validateAdminTransition(Order order, OrderStatus newStatus) {
        if (newStatus != OrderStatus.SHIPPED) {
            throw ArtelierException.badRequest("Admin can only transition orders to SHIPPED");
        }
        if (order.getStatus() != OrderStatus.PAID) {
            throw ArtelierException.badRequest(
                    "Order must be in PAID status to be shipped, current status: " + order.getStatus());
        }
    }

    /**
     * Enforces ownership and allowed status transitions for buyers.
     */
    private void validateBuyerTransition(Order order, OrderStatus newStatus, User requester) {
        if (newStatus != OrderStatus.CANCELLED) {
            throw ArtelierException.badRequest("You can only cancel your order");
        }
        if (!order.getUser().getId().equals(requester.getId())) {
            throw ArtelierException.forbidden("Access denied to this order");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw ArtelierException.badRequest(
                    "Order can only be cancelled when pending payment, current status: " + order.getStatus());
        }
    }

    /** Locks rows in id order so concurrent orders cannot oversell or deadlock each other. */
    private Map<UUID, Product> lockProducts(List<OrderRequest.OrderItemRequest> requested) {
        Map<UUID, Product> products = new HashMap<>();
        requested.stream()
                .map(OrderRequest.OrderItemRequest::productId)
                .distinct()
                .sorted()
                .forEach(id -> products.put(id, productRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> ArtelierException.notFound("Product not found: " + id))));
        return products;
    }

    /**
     * Validates available stock for products with tracked inventory.
     */
    private void validateStock(Product product, int quantity) {
        if (product.getStockType() != StockType.AVAILABLE) {
            return;
        }
        int available = product.getStockQuantity() == null ? 0 : product.getStockQuantity();
        if (available < quantity) {
            throw ArtelierException.badRequest(
                    "Insufficient stock for product: %s (available: %d)"
                            .formatted(product.getName(), available));
        }
    }

    /**
     * Decrements stock for products with tracked inventory.
     */
    private void decrementStock(Product product, int quantity) {
        if (product.getStockType() != StockType.AVAILABLE) {
            return;
        }
        product.setStockQuantity(product.getStockQuantity() - quantity);
        productRepository.save(product);
    }
}