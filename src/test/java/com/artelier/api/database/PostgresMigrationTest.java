package com.artelier.api.database;

import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PostgresMigrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan("com.artelier.api")
    @EnableJpaRepositories(basePackageClasses = ProductRepository.class)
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

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ProductRepository productRepository;

    private Category category;

    @BeforeEach
    void createCategory() {
        // The migrations don't seed categories; rolled back after each test
        category = Category.builder()
                .name("Cocina")
                .slug("cocina")
                .description("Categoría de prueba")
                .build();
        entityManager.persist(category);
        entityManager.flush();
    }

    @Test
    void createsAndEditsProductWithNativeEnum() {
        Product product = product();
        entityManager.persist(product);
        entityManager.flush();

        product.setStockType(StockType.MADE_TO_ORDER);
        product.setStockQuantity(null);
        entityManager.flush();
        // Clear the persistence context so the entity is read back from the database
        entityManager.clear();

        Product reloaded = entityManager.find(Product.class, product.getId());
        assertThat(reloaded.getStockType()).isEqualTo(StockType.MADE_TO_ORDER);
        assertThat(reloaded.getStockQuantity()).isNull();
    }

    @Test
    void restoresStockComparingAgainstNativeEnum() {
        Product product = product();
        persistAndFlush(product);

        int updated = productRepository.restoreStock(product.getId(), 2);
        // The bulk update bypasses the persistence context
        entityManager.clear();

        assertThat(updated).isEqualTo(1);
        assertThat(entityManager.find(Product.class, product.getId()).getStockQuantity()).isEqualTo(5);
    }

    @Test
    void allowsProductsWithTheSameSlug() {
        persistAndFlush(product());
        Product sameSlug = product();

        assertThatCode(() -> persistAndFlush(sameSlug))
                .doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("SpellCheckingInspection") // pg_class column names
    void everyApplicationTableHasRowLevelSecurity() {
        List<String> unprotected = jdbc.queryForList("""
                SELECT relname FROM pg_class
                WHERE relnamespace = 'public'::regnamespace AND relkind = 'r'
                  AND NOT relrowsecurity AND relname <> 'flyway_schema_history'
                """, String.class);

        assertThat(unprotected).isEmpty();
    }

    private void persistAndFlush(Product product) {
        entityManager.persist(product);
        entityManager.flush();
    }

    private Product product() {
        return Product.builder()
                .category(category)
                .name("Taza")
                .slug("taza")
                .price(BigDecimal.TEN)
                .stockType(StockType.AVAILABLE)
                .stockQuantity(3)
                .build();
    }
}