package com.artelier.api.stats.service;

import com.artelier.api.stats.dto.response.StatsResponse;

/**
 * Service contract for the aggregated metrics shown in the administrative
 * dashboard.
 *
 * <p>This service is a <em>read-only</em> façade over the order, order-item, and
 * catalog repositories. It composes several aggregates into a single
 * {@link StatsResponse} so that the controller does not need to know which
 * repository provides which metric. All computation is delegated to repository
 * queries (no in-memory aggregation over the full dataset).</p>
 *
 * <p>Implementations are expected to be <strong>transactionally read-only</strong>
 * ({@code @Transactional(readOnly = true)}) so that the four independent queries
 * observe a consistent snapshot and the persistence provider can skip dirty
 * checking.</p>
 *
 * @see StatsResponse
 * @see com.artelier.api.stats.controller.StatsController
 */
public interface StatsService {

    /**
     * Returns the dashboard metrics: sales generated in the current UTC month,
     * pending orders, active products, and the top-selling product.
     *
     * <p>All metrics are computed against the same reference instant (the start
     * of the current UTC month) and the same snapshot, so the response is
     * internally consistent. The method never returns {@code null}; the
     * top-selling product may be {@code null} when no product has been sold yet
     * (see {@link StatsResponse#topSellingProduct()}).</p>
     *
     * @return the dashboard metrics; never {@code null}
     */
    StatsResponse getStats();
}