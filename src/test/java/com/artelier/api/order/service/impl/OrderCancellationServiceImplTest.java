package com.artelier.api.order.service.impl;

import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.exception.OrderNotFoundException;
import com.artelier.api.order.repository.OrderRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("OrderCancellationService")
class OrderCancellationServiceImplTest {

    @Mock private OrderRepository orderRepository;
    @Mock private ProductRepository productRepository;

    @InjectMocks private OrderCancellationServiceImpl service;

    private final UUID orderId = UUID.randomUUID();

    private OrderItem item(UUID productId, int quantity) {
        Product product = mock(Product.class);
        when(product.getId()).thenReturn(productId);

        OrderItem item = mock(OrderItem.class);
        when(item.getProduct()).thenReturn(product);
        when(item.getQuantity()).thenReturn(quantity);
        return item;
    }

    @Test
    @DisplayName("cancels a pending order and restores the stock of every item")
    void cancelsAndRestoresStock() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .items(List.of(item(first, 2), item(second, 1)))
                .build();
        when(orderRepository.cancelIfPending(orderId)).thenReturn(1);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertTrue(service.cancelIfPending(orderId));

        verify(productRepository).restoreStock(first, 2);
        verify(productRepository).restoreStock(second, 1);
    }

    @Test
    @DisplayName("an order that is no longer pending keeps its stock untouched")
    void doesNothingWhenNotPending() {
        when(orderRepository.cancelIfPending(orderId)).thenReturn(0);

        assertFalse(service.cancelIfPending(orderId));

        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("fails if the cancelled order cannot be read")
    void failsWhenOrderIsMissing() {
        when(orderRepository.cancelIfPending(orderId)).thenReturn(1);
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> service.cancelIfPending(orderId));
    }
}