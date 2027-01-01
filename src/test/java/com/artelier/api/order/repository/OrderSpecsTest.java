package com.artelier.api.order.repository;

import com.artelier.api.auth.bootstrap.OwnerBootstrap;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.config.PostgresTestConfig;
import com.artelier.api.order.dto.response.AdminOrderResponse;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.mapper.OrderMapper;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link OrderSpecs} and the item fetch query against a real PostgreSQL.
 */
@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false"
})
@Import(PostgresTestConfig.class)
@Transactional
@DisplayName("OrderSpecs")
class OrderSpecsTest {

    /** Replaced by a mock so that starting the context never sends the OWNER email. */
    @MockitoBean
    private OwnerBootstrap ownerBootstrap;

    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private EntityManager entityManager;

    private Order save() {
        User user = userRepository.save(User.builder()
                .username("qzx_buyer")
                .firstName("Qzxána")
                .lastName("Pérez")
                .role(Role.BUYER)
                .status(UserStatus.ACTIVE)
                .phoneCountryCode("+57")
                .phoneNumber("3009998877")
                .build());
        Category category = new Category();
        category.setName("qzx-orders");
        category.setSlug("qzx-orders");
        categoryRepository.save(category);
        Product product = productRepository.save(Product.builder()
                .name("Qzx Taza")
                .slug("qzx-taza")
                .price(new BigDecimal("10.00"))
                .stockType(StockType.AVAILABLE)
                .stockQuantity(1)
                .isCustomOrder(false)
                .isActive(true)
                .category(category)
                .build());
        Order order = Order.builder()
                .user(user)
                .status(OrderStatus.PAID)
                .customerEmail("qzx.buyer@example.com")
                .subtotal(new BigDecimal("10.00"))
                .total(new BigDecimal("15.00"))
                .shippingAddress("Calle 1")
                .build();
        order.getItems().add(OrderItem.builder()
                .order(order)
                .product(product)
                .quantity(1)
                .unitPrice(new BigDecimal("10.00"))
                .build());
        return orderRepository.saveAndFlush(order);
    }

    @Test
    @DisplayName("filters by text, status and date range")
    void filters() {
        save();
        var mine = OrderSpecs.matches("qzxana perez");
        Instant now = Instant.now();

        assertThat(orderRepository.findAll(mine)).hasSize(1);
        assertThat(orderRepository.findAll(OrderSpecs.matches("qzx.buyer@"))).hasSize(1);
        assertThat(orderRepository.findAll(OrderSpecs.matches("3009998877"))).hasSize(1);
        assertThat(orderRepository.findAll(mine.and(OrderSpecs.hasStatus(OrderStatus.SHIPPED)))).isEmpty();
        assertThat(orderRepository.findAll(mine.and(OrderSpecs.createdFrom(now.minus(1, ChronoUnit.DAYS))))).hasSize(1);
        assertThat(orderRepository.findAll(mine.and(OrderSpecs.createdBefore(now.minus(1, ChronoUnit.DAYS))))).isEmpty();
    }

    @Test
    @DisplayName("fetches items and maps the administrative view")
    void fetchAndMap() {
        Order saved = save();
        entityManager.clear();

        Order loaded = orderRepository.findWithItemsByIdIn(List.of(saved.getId())).getFirst();
        AdminOrderResponse response = orderMapper.toAdminResponse(loaded);

        assertThat(response.customerName()).isEqualTo("Qzxána Pérez");
        assertThat(response.contactPhone()).isEqualTo("+57 3009998877");
        assertThat(response.shippingCost()).isEqualByComparingTo("5.00");
        assertThat(response.items()).hasSize(1);
    }
}
