package com.artelier.api.order.service;

import java.time.LocalDate;
import com.artelier.api.order.dto.response.AdminOrderResponse;
import com.artelier.api.order.dto.request.OrderRequest;
import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for order creation, retrieval, cancellation, and manual status transitions.
 *
 * <p>Three families of operations coexist:</p>
 * <ul>
 *   <li><b>User-facing</b> methods that take a {@link User requester} and
 *       enforce role-based access ({@code ADMIN} sees everything, {@code BUYER}
 *       only their own orders).</li>
 *   <li>{@link #updateOrderStatusInternal(UUID, OrderStatus)}, reserved for the
 *       payment flow, which bypasses the role guard and applies the raw status
 *       transition.</li>
 *   <li>{@link #cancelIfPending(UUID)}, which cancels a pending order and restores
 *       its inventory stock.</li>
 * </ul>
 *
 * @see com.artelier.api.order.service.impl.OrderServiceImpl
 */
public interface OrderService {

    // --- Creation ---

    /**
     * Creates a new order for the given user.
     *
     * <p>Stock is validated at creation time and unit prices are captured as
     * snapshots. The order starts in {@link OrderStatus#PENDING_PAYMENT}.</p>
     *
     * @param request the items, shipping address and optional notes
     * @param userId  the owner of the order; must not be {@code null}
     * @return the created order
     * @throws com.artelier.api.shared.exception.ArtelierException if the user
     *         is not found, the user has no primary email, a product is missing
     *         or its stock is insufficient
     */
    OrderResponse createOrder(OrderRequest request, UUID userId);

    // --- Queries ---

    /**
     * Returns the full order history of the given user, most recent first.
     *
     * @param userId the owner identifier; must not be {@code null}
     * @return the user's orders; never {@code null}, possibly empty
     */
    List<OrderResponse> getMyOrders(UUID userId);

    /**
     * Returns a paginated list of orders, scoped to the caller's role.
     *
     * <p>Admins see every order; buyers see only their own. When
     * {@code status} is non-{@code null} the result is additionally filtered by
     * that status.</p>
     *
     * @param status    optional status filter; may be {@code null}
     * @param pageable  pagination and sorting; must not be {@code null}
     * @param requester the authenticated user; must not be {@code null}
     * @return a page of orders
     */
    Page<OrderResponse> getAllOrders(OrderStatus status, Pageable pageable, User requester);

    /**
     * Returns a single order enforcing ownership: admins can access any order,
     * buyers only their own.
     *
     * @param orderId   the order identifier; must not be {@code null}
     * @param requester the authenticated user; must not be {@code null}
     * @return the requested order
     * @throws com.artelier.api.order.exception.OrderNotFoundException if the order does not exist
     * @throws com.artelier.api.shared.exception.ArtelierException      with {@code 403} if a buyer tries to access another user's order
     */
    OrderResponse getOrderById(UUID orderId, User requester);

    // --- Administration ---

    /**
     * Returns a page of all orders with customer data.
     *
     * @param search   customer name, email, phone or guide; {@code null} or blank disables it
     * @param status   optional status filter; may be {@code null}
     * @param from     first day included (America/Bogota); may be {@code null}
     * @param to       last day included (America/Bogota); may be {@code null}
     * @param pageable pagination and sorting; must not be {@code null}
     * @return the page of matching orders
     * @throws com.artelier.api.shared.exception.ArtelierException with {@code 400} if {@code from} is after {@code to}
     */
    Page<AdminOrderResponse> listForAdmin(String search, OrderStatus status, LocalDate from, LocalDate to,
                                          Pageable pageable);

    /**
     * Returns one order with customer data.
     *
     * @param orderId the order identifier
     * @return the order
     * @throws com.artelier.api.order.exception.OrderNotFoundException if it does not exist
     */
    AdminOrderResponse getForAdmin(UUID orderId);

    /**
     * Marks a paid order as shipped and records its shipping guide.
     *
     * @param orderId       the order identifier
     * @param trackingGuide shipping guide number; must not be {@code null}
     * @return the shipped order
     * @throws com.artelier.api.order.exception.OrderNotFoundException if it does not exist
     * @throws com.artelier.api.shared.exception.ArtelierException     with {@code 400} if the order is not paid
     */
    AdminOrderResponse ship(UUID orderId, String trackingGuide);

    // --- Status & Lifecycle ---

    /**
     * Updates the status of an order subject to role-specific rules.
     *
     * <ul>
     *   <li>Admin: only {@code PAID → SHIPPED}.</li>
     *   <li>Buyer: only {@code PENDING_PAYMENT → CANCELLED} on their own order.</li>
     * </ul>
     *
     * @param orderId   the order identifier; must not be {@code null}
     * @param newStatus the target status; must not be {@code null}
     * @param requester the authenticated user; must not be {@code null}
     * @return the updated order
     * @throws com.artelier.api.order.exception.OrderNotFoundException    if the order does not exist
     * @throws com.artelier.api.order.exception.InvalidOrderStateException if the current status does not allow the transition
     * @throws com.artelier.api.shared.exception.ArtelierException         with {@code 403} if a buyer tries to modify another user's order
     */
    OrderResponse updateOrderStatus(UUID orderId, OrderStatus newStatus, User requester);

    /**
     * Applies a status transition bypassing the role guard. Reserved for the
     * payment flow.
     *
     * <p>Canceled orders cannot be modified: attempting to do so results in a
     * {@code 400 Bad Request}.</p>
     *
     * @param orderId   the order identifier; must not be {@code null}
     * @param newStatus the target status; must not be {@code null}
     * @throws com.artelier.api.order.exception.OrderNotFoundException if the order does not exist
     * @throws com.artelier.api.shared.exception.ArtelierException      with {@code 400} if the order is canceled
     */
    void updateOrderStatusInternal(UUID orderId, OrderStatus newStatus);

    /**
     * Cancels a pending order and restores its items to inventory.
     *
     * @param orderId identifier of the order to cancel
     * @return {@code true} if the order was canceled and stock restored, or
     *         {@code false} if the order was no longer pending payment
     */
    boolean cancelIfPending(UUID orderId);
}