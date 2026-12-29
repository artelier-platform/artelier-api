package com.artelier.api.order.service;

import java.util.UUID;

public interface OrderCancellationService {

    /**
     * Cancels a pending order and restores its items to inventory.
     *
     * @param orderId identifier of the order to cancel
     * @return {@code true} if the order was canceled and stock restored, or
     *         {@code false} if the order was no longer pending payment
     */
    boolean cancelIfPending(UUID orderId);
}