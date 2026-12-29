package com.artelier.api.stats.service.impl;

import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.order.dto.projection.TopProductProjection;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.repository.OrderItemRepository;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.stats.dto.response.StatsResponse;
import com.artelier.api.stats.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/**
 * Default implementation of {@link StatsService}.
 *
 * <p>Composes four independent repository queries into a single
 * {@link StatsResponse}: month-to-date paid sales, pending orders, active
 * products, and the top-selling product. Each metric is computed by the database
 * (aggregate functions or projections), never by loading full tables into
 * memory, so the cost stays proportional to the result set rather than to the
 * dataset size.</p>
 *
 * <p><strong>Time zone.</strong> The month boundary is computed in
 * {@link ZoneOffset#UTC}: "current month" means the UTC month, not the JVM's
 * default zone. This is deliberate — the dashboard is served to operators
 * across time zones and must not change meaning depending on where the
 * application is deployed. If a per-tenant or per-operator time zone is ever
 * required, the reference instant must be passed in explicitly rather than
 * read from the environment.</p>
 *
 * <p><strong>Top product.</strong> Only the first row of the top-selling
 * projection is used ({@code PageRequest.of(0, 1)}). The result is intentionally
 * capped at one so that the query does not sort the entire order-item history
 * when only the leader is needed. An empty result (no sales yet) yields a
 * {@code null} {@code topSellingProduct}, which is a valid dashboard state.</p>
 *
 * <p>This class performs no authorization: access control is enforced at the
 * controller level ({@code @PreAuthorize("hasRole('ADMIN')")} on
 * {@code StatsController}).</p>
 *
 * @see StatsService
 * @see StatsResponse
 */
@Service
@RequiredArgsConstructor
public class StatsServiceImpl implements StatsService {

    /**
     * Repository providing month-to-date paid sales and pending-order counts.
     */
    private final OrderRepository orderRepository;

    /**
     * Repository providing the top-selling product projection.
     */
    private final OrderItemRepository orderItemRepository;

    /**
     * Repository providing the active-product count.
     */
    private final ProductRepository productRepository;

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");

    /**
     * Returns the dashboard metrics: sales generated in the current month (America/Bogota),
     * pending orders, active products, and the top-selling product.
     *
     * <p>The reference instant is the first day of the current month (America/Bogota) at
     * midnight UTC, computed via {@link YearMonth#now(ZoneId)} so that the
     * boundary is stable regardless of the JVM's default time zone. All four
     * queries execute within a single read-only transaction, so the response is
     * internally consistent (e.g. {@code pendingOrders} and
     * {@code totalSalesThisMonth} cannot observe different commits).</p>
     *
     * <p>{@code topSellingProduct} is {@code null} when the projection returns no
     * rows, which happens when no product has been sold yet. The numerical
     * fields are never {@code null}.</p>
     *
     * @return the dashboard metrics; never {@code null}
     */
    @Override
    @Transactional(readOnly = true)
    public StatsResponse getStats() {

        Instant startOfMonth = YearMonth.now(BUSINESS_ZONE)
                .atDay(1)
                .atStartOfDay()
                .atZone(BUSINESS_ZONE)
                .toInstant();

        BigDecimal totalSales = orderRepository.sumTotalSalesSince(startOfMonth);

        long pendingOrders = orderRepository.countByStatus(OrderStatus.PENDING_PAYMENT);

        long activeProducts = productRepository.countByIsActiveTrue();

        List<TopProductProjection> top = orderItemRepository
                .findTopSellingProducts(PageRequest.of(0, 1));

        StatsResponse.TopProduct topProduct = top.isEmpty() ? null :
                new StatsResponse.TopProduct(
                        top.getFirst().getId(),
                        top.getFirst().getName(),
                        top.getFirst().getTotalSold()
                );

        return new StatsResponse(totalSales, pendingOrders, activeProducts, topProduct);
    }
}