package com.artelier.api.order.service.impl;

import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.exception.OrderNotFoundException;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.order.service.OrderCancellationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Default implementation of {@link OrderCancellationService} that atomically
 * cancels pending orders and restores finite inventory in a single database
 * transaction.
 *
 * @see OrderCancellationService
 */
@Service
@RequiredArgsConstructor
public class OrderCancellationServiceImpl implements OrderCancellationService {

    /**
     * Repository used to atomically cancel pending orders and reload order
     * items.
     */
    private final OrderRepository orderRepository;

    /**
     * Repository used to restore product stock quantities after cancellation.
     */
    private final ProductRepository productRepository;

    /**
     * {@inheritDoc}
     *
     * <p>Attempts an atomic transition to cancelled state via
     * {@link OrderRepository#cancelIfPending(UUID)}; if no row is updated,
     * returns {@code false} without touching inventory. Otherwise loads the
     * order and restores stock for each item.</p>
     *
     * @throws OrderNotFoundException if the order disappears after the update
     *                                check
     */
    @Override
    @Transactional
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
}