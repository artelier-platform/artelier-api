package com.artelier.api.order.service.impl;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.exception.OrderNotFoundException;
import com.artelier.api.order.repository.OrderRepository;
import com.artelier.api.order.service.OrderCancellationService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
@Service
@RequiredArgsConstructor
public class OrderCancellationServiceImpl implements OrderCancellationService {
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    @Override
    @Transactional
    @CacheEvict(value = "products", allEntries = true)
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
