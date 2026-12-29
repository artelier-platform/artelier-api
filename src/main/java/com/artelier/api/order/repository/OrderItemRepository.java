package com.artelier.api.order.repository;

import com.artelier.api.order.dto.projection.TopProductProjection;
import com.artelier.api.order.entity.OrderItem;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link OrderItem} entities.
 *
 * @see OrderItem
 */
@SuppressWarnings("unused")
@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    /**
     * Returns the top-selling products by total units sold, sorted descending.
     *
     * <p>The query aggregates quantities across every order, so canceled or
     * unpaid orders are included. Callers that need to restrict to paid orders
     * should add a {@code WHERE o.status = PAID} clause or a separate query.</p>
     *
     * @param pageable pagination to limit the number of results
     * @return the projected list of top-selling products, most sold first
     */
    @Query("SELECT oi.product.id AS id, oi.product.name AS name, SUM(oi.quantity) AS totalSold " +
            "FROM OrderItem oi " +
            "WHERE oi.order.status IN (com.artelier.api.order.enums.OrderStatus.PAID, " +
            "com.artelier.api.order.enums.OrderStatus.PROCESSING, " +
            "com.artelier.api.order.enums.OrderStatus.SHIPPED) " +
            "GROUP BY oi.product.id, oi.product.name " +
            "ORDER BY SUM(oi.quantity) DESC")
    List<TopProductProjection> findTopSellingProducts(Pageable pageable);
}