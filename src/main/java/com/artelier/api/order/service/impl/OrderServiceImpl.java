package com.artelier.api.order.service.impl;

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
import com.artelier.api.order.service.OrderCancellationService;
import com.artelier.api.order.service.OrderService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.repository.UserRepository;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Default {@link OrderService} implementation.
 *
 * <p>Owns the order domain rules: account and product availability checks, stock
 * validation at creation time, pricing snapshotting, role-based visibility and
 * the allowed manual status transitions. Payment-driven transitions
 * ({@code PENDING_PAYMENT → PROCESSING}, {@code PROCESSING → PAID}, etc.) are
 * delegated to {@link #updateOrderStatusInternal(UUID, OrderStatus)} so they
 * bypass the user-facing role guard.</p>
 *
 * <p>Manual transitions that are not allowed (wrong target status or an order in
 * the wrong state) are reported as {@code 400 Bad Request}, as documented by the
 * {@code PATCH /orders/{id}/status} endpoint.</p>
 *
 * <p>Read endpoints are annotated {@code @Transactional(readOnly = true)} so the
 * lazy {@code user} and {@code items} associations mapped by
 * {@link OrderMapper} can be resolved inside the transaction.</p>
 *
 * @see OrderService
 */
@Service
@AllArgsConstructor
@Transactional
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemMapper orderItemMapper;
    private final OrderMapper orderMapper;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final OrderCancellationService orderCancellationService;

    /**
     * {@inheritDoc}
     *
     * <p>Only {@code ACTIVE} accounts can place orders (403 otherwise). Inactive
     * products are rejected with 400. The unit price of each item is copied from
     * the product's current price at creation time and the subtotal/total are
     * computed from that snapshot. Stock is decremented for products with a
     * finite inventory.</p>
     */
    @Override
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

        for (OrderRequest.OrderItemRequest itemRequest : request.items()) {
            Product product = productRepository.findById(itemRequest.productId())
                    .orElseThrow(() -> ArtelierException.notFound(
                            "Product not found: " + itemRequest.productId()));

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

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<OrderResponse> getMyOrders(UUID userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(orderMapper::toResponse)
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Admins see every order; buyers see only their own. The optional
     * {@code status} filter is applied in both branches.</p>
     */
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

    /**
     * {@inheritDoc}
     *
     * <p>Role-specific rules (every violation is a {@code 400}, except
     * ownership, which is a {@code 403}):</p>
     * <ul>
     *   <li><b>ADMIN</b>: only {@code PAID → SHIPPED} is allowed.</li>
     *   <li><b>BUYER</b>: only {@code PENDING_PAYMENT → CANCELLED} on their own
     *       order is allowed.</li>
     * </ul>
     *
     * <p>Cancelling returns the items to stock through
     * {@link OrderCancellationService}.</p>
     */
    @Override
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

    /**
     * {@inheritDoc}
     *
     * <p>Bypasses the role guard: this method is reserved for the payment flow
     * (which is not performed by an end user). Canceled orders cannot be
     * modified.</p>
     */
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
     * {@inheritDoc}
     */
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

    // =========================================================
    // Helpers
    // =========================================================

    /**
     * Cancels a pending order and reads it again, since the bulk update clears the
     * persistence context.
     */
    private OrderResponse cancelAndReload(UUID orderId) {
        if (!orderCancellationService.cancelIfPending(orderId)) {
            throw ArtelierException.badRequest("Order is no longer pending payment");
        }
        return orderMapper.toResponse(orderRepository.findById(orderId)
                .orElseThrow(() -> OrderNotFoundException.byId(orderId)));
    }

    /**
     * Applies the role guard for an admin-driven status transition.
     *
     * <p>Only {@code PAID → SHIPPED} is allowed for admins.</p>
     *
     * @param order     the order being transitioned
     * @param newStatus the requested target status
     * @throws ArtelierException with {@code 400} if the target is not {@code SHIPPED}
     *                           or the order is not in {@link OrderStatus#PAID}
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
     * Applies the role guard for a buyer-driven status transition.
     *
     * <p>Only {@code PENDING_PAYMENT → CANCELLED} on the buyer's own order is
     * allowed.</p>
     *
     * @param order     the order being transitioned
     * @param newStatus the requested target status
     * @param requester the authenticated buyer
     * @throws ArtelierException with {@code 400} if the target is not {@code CANCELLED}
     *                           or the order is not in {@link OrderStatus#PENDING_PAYMENT}
     * @throws ArtelierException with {@code 403} if the buyer does not own the order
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

    /**
     * Validates that the product has enough stock for the requested quantity.
     *
     * <p>Products whose stock type is {@code UNLIMITED} skip the check. A tracked
     * product with a {@code null} quantity counts as zero available.</p>
     *
     * @param product  the product being purchased
     * @param quantity the requested quantity; must be at least 1
     * @throws ArtelierException with {@code 400 Bad Request} if stock is
     *                           insufficient
     */
    private void validateStock(Product product, int quantity) {
        if (product.getStockType() == null
                || product.getStockType() == StockType.UNLIMITED) {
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
     * Decrements the product's available stock by the given quantity, unless
     * its stock type is {@code UNLIMITED}.
     *
     * <p>The product is expected to be managed by the current persistence
     * context; the change is flushed when the order transaction commits.</p>
     *
     * @param product  the product being purchased
     * @param quantity the number of units to decrement
     */
    private void decrementStock(Product product, int quantity) {
        if (product.getStockType() == null
                || product.getStockType() == StockType.UNLIMITED) {
            return;
        }
        product.setStockQuantity(product.getStockQuantity() - quantity);
        productRepository.save(product);
    }
}