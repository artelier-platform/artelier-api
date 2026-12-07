package com.artelier.api.order.dto.projection;

import com.artelier.api.order.repository.OrderItemRepository;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Projection interface for the top-selling products query.
 *
 * <p>Spring Data JPA maps the {@code SELECT ... AS <alias>} columns from the
 * aggregate query to the getter methods declared here by alias name.</p>
 *
 * @see OrderItemRepository#findTopSellingProducts(Pageable)
 */
@SuppressWarnings("SameReturnValue")
public interface TopProductProjection {

    /**
     * Returns the product identifier.
     *
     * @return the product UUID
     */
    UUID getId();


    /**
     * Returns the product name.
     *
     * @return the product name
     */
    String getName();

    /**
     * Returns the total number of units sold for the product across all orders.
     *
     * @return the aggregated quantity sold
     */
    Long getTotalSold();
}