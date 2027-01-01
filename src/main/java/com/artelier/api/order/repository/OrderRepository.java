package com.artelier.api.order.repository;

import java.util.Collection;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Order} entities.
 *
 * <p>The role-aware list endpoints are backed by pairs of derived queries
 * ({@code findByUser}, {@code findByStatus}, ...): the service picks the right
 * one based on the caller's role and whether a status filter was supplied.</p>
 *
 * @see Order
 */
@SuppressWarnings("unused")
@Repository
public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    /**
     * Returns a filtered page of orders with their owners already loaded.
     *
     * @param spec     filters to apply
     * @param pageable pagination and sorting
     * @return the page of matching orders
     */
    @Override
    @EntityGraph(attributePaths = "user")
    Page<Order> findAll(Specification<Order> spec, Pageable pageable);

    /**
     * Loads items, products and reviews of the given orders in one query,
     * avoiding one query per line item.
     *
     * @param ids order identifiers; must not be empty
     * @return the orders with their items initialized
     */
    @Query("""
            select distinct o from Order o
            left join fetch o.items i
            left join fetch i.product
            left join fetch i.review
            where o.id in :ids
            """)
    List<Order> findWithItemsByIdIn(@Param("ids") Collection<UUID> ids);


    /**
     * Returns a page of orders owned by the given user filtered by status.
     *
     * @param requester the buyer who owns the orders
     * @param status    the status to filter on
     * @param pageable  pagination and sorting
     * @return the page of matching orders
     */
    Page<Order> findByUserAndStatus(User requester, OrderStatus status, Pageable pageable);

    /**
     * Returns a page of orders owned by the given user, regardless of status.
     *
     * @param requester the buyer who owns the orders
     * @param pageable  pagination and sorting
     * @return the page of matching orders
     */
    Page<Order> findByUser(User requester, Pageable pageable);

    /**
     * Returns a page of orders in the given status, regardless of owner.
     *
     * <p>Intended for admin listings.</p>
     *
     * @param status   the status to filter on
     * @param pageable pagination and sorting
     * @return the page of matching orders
     */
    Page<Order> findByStatus(OrderStatus status, Pageable pageable);

    /**
     * Returns the full order history of a user, sorted by creation date
     * descending (most recent first).
     *
     * @param userId the owner identifier
     * @return the user's orders, most recent first
     */
    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);

    /**
     * Counts the number of orders in the given status.
     *
     * @param status the status to count
     * @return the number of orders in that status
     */
    long countByStatus(OrderStatus status);

    /**
     * Sums the total amount of paid orders created since the given instant.
     *
     * <p>{@code COALESCE} guarantees a non-null {@link BigDecimal} result when
     * no rows match, avoiding {@code NullPointerException} in callers.</p>
     *
     * @param startOfMonth the lower bound on {@code createdAt} (inclusive)
     * @return the total sales amount, or {@code 0} when there are no matches
     */
    @Query("SELECT COALESCE(SUM(o.total), 0) FROM Order o " +
            "WHERE o.status IN (com.artelier.api.order.enums.OrderStatus.PAID, " +
            "com.artelier.api.order.enums.OrderStatus.PROCESSING, " +
            "com.artelier.api.order.enums.OrderStatus.SHIPPED) " +
            "AND o.createdAt >= :startOfMonth")
    BigDecimal sumTotalSalesSince(@Param("startOfMonth") Instant startOfMonth);

    /**
     * Returns up to 100 orders in the given status created before {@code cutoff},
     * ordered oldest first.
     *
     * <p>Intended for bounded batch expiration or cleanup jobs.</p>
     *
     * @param status the order status to match
     * @param cutoff exclusive upper bound on {@code createdAt}
     * @return up to 100 matching orders, oldest first
     */
    List<Order> findTop100ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(OrderStatus status, Instant cutoff);

    /**
     * Atomically transitions an order from {@link OrderStatus#PENDING_PAYMENT}
     * to {@link OrderStatus#CANCELLED} and clears/flushes the persistence context.
     *
     * @param id identifier of the order to cancel
     * @return {@code 1} if this caller cancelled the order, or {@code 0} if it
     *         did not exist or was no longer pending payment
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update Order o set o.status = com.artelier.api.order.enums.OrderStatus.CANCELLED
        where o.id = :id and o.status = com.artelier.api.order.enums.OrderStatus.PENDING_PAYMENT
        """)
    int cancelIfPending(@Param("id") UUID id);

    /**
     * Acquires a row-level write lock for the duration of the transaction only
     * if the order is still in {@link OrderStatus#PENDING_PAYMENT}.
     *
     * @param id identifier of the order to lock
     * @return {@code 1} if the lock was acquired, or {@code 0} otherwise
     */
    @Modifying
    @Query("""
        update Order o set o.status = o.status
        where o.id = :id and o.status = com.artelier.api.order.enums.OrderStatus.PENDING_PAYMENT
        """)
    int lockIfPending(@Param("id") UUID id);
}