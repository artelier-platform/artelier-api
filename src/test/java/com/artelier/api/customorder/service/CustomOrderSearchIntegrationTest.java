package com.artelier.api.customorder.service;

import com.artelier.api.auth.bootstrap.OwnerBootstrap;
import com.artelier.api.config.PostgresTestConfig;
import com.artelier.api.customorder.entity.CustomOrder;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.repository.CustomOrderRepository;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false"
})
@Import(PostgresTestConfig.class)
@Transactional
@DisplayName("Custom order search (PostgreSQL)")
class CustomOrderSearchIntegrationTest {

    @MockitoBean
    private OwnerBootstrap ownerBootstrap;

    @Autowired
    private CustomOrderService service;
    @Autowired
    private CustomOrderRepository customOrderRepository;
    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("filters by status and matches description or customer, ignoring accents")
    void searches() {
        User user = userRepository.saveAndFlush(User.builder()
                .username("qzxana").firstName("Qzx Ana").lastName("Pérez")
                .role(Role.BUYER).status(UserStatus.ACTIVE).build());
        customOrderRepository.saveAndFlush(CustomOrder.builder()
                .user(user).description("Qzx búho tallado").build());

        assertThat(count("qzx buho", null)).isEqualTo(1);
        assertThat(count("qzx ana perez", CustomOrderStatus.NEW)).isEqualTo(1);
        assertThat(count("qzxana", CustomOrderStatus.REJECTED)).isZero();
        assertThat(count("qzx nothing", null)).isZero();
    }

    private long count(String search, CustomOrderStatus status) {
        return service.list(search, status, PageRequest.of(0, 20)).getTotalElements();
    }
}
