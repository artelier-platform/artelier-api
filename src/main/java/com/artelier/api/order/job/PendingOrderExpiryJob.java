package com.artelier.api.order.job;

import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.order.service.OrderCancellationService;
import com.artelier.api.shared.config.properties.OrderExpiryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Scheduled job that periodically expires orders stuck in
 * {@link OrderStatus#PENDING_PAYMENT} past the configured TTL.
 *
 * <p>Each expired order is processed independently via
 * {@link OrderCancellationService#cancelIfPending(UUID)} so a failure on one
 * order does not abort the rest of the batch.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingOrderExpiryJob {

    /**
     * Repository used to query bounded batches of expired pending orders.
     */
    private final OrderRepository orderRepository;

    /**
     * Service responsible for atomically cancelling each order and restoring
     * product stock.
     */
    private final OrderCancellationService cancellationService;

    /**
     * Configuration properties defining the order expiration TTL.
     */
    private final OrderExpiryProperties properties;

    /**
     * Finds up to 100 pending orders created before the cutoff instant (oldest
     * first) and attempts to expire each one.
     */
    @Scheduled(fixedDelayString = "${orders.expiry.interval:5m}")
    public void expirePendingOrders() {
        Instant cutoff = Instant.now().minus(properties.getTtl());

        orderRepository
                .findTop100ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(OrderStatus.PENDING_PAYMENT, cutoff)
                .forEach(order -> expire(order.getId()));
    }

    /**
     * Attempts to expire a single order inside its own service transaction,
     * logging successes and isolating runtime failures so batch processing
     * continues.
     *
     * @param orderId identifier of the order to expire
     */
    private void expire(UUID orderId) {
        try {
            if (cancellationService.cancelIfPending(orderId)) {
                log.info("Expired pending order {}", orderId);
            }
        } catch (RuntimeException e) {
            log.error("Could not expire order {}", orderId, e);
        }
    }
}