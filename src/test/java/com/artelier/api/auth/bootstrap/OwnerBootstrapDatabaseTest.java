package com.artelier.api.auth.bootstrap;

import com.artelier.api.auth.service.AuthService;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OwnerBootstrapDatabaseTest {

    private static final String EMAIL = "owner@example.com";

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan("com.artelier.api")
    @EnableJpaRepositories(basePackageClasses = UserRepository.class)
    static class Config {
    }

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
    }

    @Autowired private UserRepository userRepository;
    @Autowired private UserEmailRepository userEmailRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    private final AuthService authService = mock(AuthService.class);

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM users");
    }

    private void run() {
        AppProperties properties = new AppProperties();
        properties.setOwnerEmail(EMAIL);
        new OwnerBootstrap(userRepository, userEmailRepository, properties, authService)
                .run(new DefaultApplicationArguments());
    }

    private int owners() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM users WHERE role::text = 'OWNER'", Integer.class);
    }

    private UUID user(String username) {
        return jdbc.queryForObject(
                "INSERT INTO users (username, first_name, last_name) VALUES (?, 'Ana', 'Ruiz') RETURNING id",
                UUID.class, username);
    }

    @Test
    void createsExactlyOneOwnerAcrossRestarts() {
        run();
        run();

        assertThat(owners()).isEqualTo(1);
        verify(authService, times(1)).forgotPassword(any());
    }

    /** BUG: anyone can register the username "owner" and block startup. */
    @Test
    void squattedUsernameDoesNotBlockStartup() {
        user("owner");

        assertThatCode(this::run).doesNotThrowAnyException();
        assertThat(owners()).isEqualTo(1);
    }

    /** BUG: an unverified registration with the owner email blocks startup. */
    @Test
    void squattedUnverifiedEmailDoesNotBlockStartup() {
        jdbc.update("INSERT INTO user_emails (user_id, email) VALUES (?, ?)", user("squatter"), EMAIL);

        assertThatCode(this::run).doesNotThrowAnyException();
    }

    /** Non-deterministic: it may pass even while the race exists. */
    @Test
    void concurrentInstancesAllStart() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var results = new ArrayList<Future<?>>();
            for (int i = 0; i < 8; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    run();
                    return null;
                }));
            }
            start.countDown();
            for (var result : results) {
                assertThatCode(result::get).doesNotThrowAnyException();
            }
        }
        assertThat(owners()).isEqualTo(1);
        verify(authService, times(1)).forgotPassword(any());
    }

    /** BUG: app_is_privileged() ignores OWNER, so RLS hides other users' orders. */
    @Test
    void ownerSeesEveryOrderUnderRls() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update("""
                    INSERT INTO orders (user_id, status, customer_email, subtotal, total, shipping_address)
                    VALUES (?, 'PAID', 'a@example.com', 1, 1, 'Calle 1')
                    """, user("buyer"));
            jdbc.execute("SET LOCAL ROLE artelier_app");
            jdbc.execute("SELECT set_config('app.role', 'OWNER', true)");

            assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class)).isEqualTo(1);
        });
    }
}
