package com.artelier.api.order.job;

import com.artelier.api.order.entity.Order;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.order.service.OrderCancellationService;
import com.artelier.api.shared.config.properties.OrderExpiryProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PendingOrderExpiryJob")
class PendingOrderExpiryJobTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderCancellationService cancellationService;

    private PendingOrderExpiryJob job;

    @BeforeEach
    void setUp() {
        OrderExpiryProperties properties = new OrderExpiryProperties();
        properties.setTtl(Duration.ofHours(24));
        job = new PendingOrderExpiryJob(orderRepository, cancellationService, properties);
    }

    private Order order() {
        return Order.builder().id(UUID.randomUUID()).build();
    }

    private void givenExpired(Order... orders) {
        when(orderRepository.findTop100ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                eq(OrderStatus.PENDING_PAYMENT), any(Instant.class)))
                .thenReturn(List.of(orders));
    }

    @Test
    @DisplayName("searches for pending orders older than the TTL")
    void usesTtlAsCutoff() {
        givenExpired();
        Instant before = Instant.now().minus(Duration.ofHours(24));

        job.expirePendingOrders();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(orderRepository).findTop100ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                eq(OrderStatus.PENDING_PAYMENT), cutoff.capture());
        assertThat(cutoff.getValue())
                .isBetween(before, Instant.now().minus(Duration.ofHours(24)));
        verifyNoInteractions(cancellationService);
    }

    @Test
    @DisplayName("a failing order does not stop the rest of the batch")
    void continuesAfterFailure() {
        Order failing = order();
        Order next = order();
        givenExpired(failing, next);
        when(cancellationService.cancelIfPending(failing.getId()))
                .thenThrow(new RuntimeException("boom"));
        when(cancellationService.cancelIfPending(next.getId())).thenReturn(true);

        assertDoesNotThrow(() -> job.expirePendingOrders());

        verify(cancellationService).cancelIfPending(next.getId());
    }
}