package com.artelier.api.catalog.service;

import com.artelier.api.auth.bootstrap.OwnerBootstrap;
import com.artelier.api.config.PostgresTestConfig;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Search behavior against a real PostgreSQL: mocks cannot prove what the query matches.
 * Every name carries the "qzx" marker to stay isolated from seeded data.
 */
@SuppressWarnings("SpellCheckingInspection")
@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false"
})
@Import(PostgresTestConfig.class)
@Transactional
@DisplayName("Product search (PostgreSQL)")
class ProductSearchIntegrationTest {

    /** Replaced by a mock so that starting the context never sends the OWNER email. */
    @MockitoBean
    private OwnerBootstrap ownerBootstrap;

    @Autowired
    private ProductService service;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;

    private Category category;

    @BeforeEach
    void setUp() {
        category = saveCategory("qzx-category");
    }

    private Category saveCategory(String slug) {
        Category entity = new Category();
        entity.setName(slug);
        entity.setSlug(slug);
        return categoryRepository.save(entity);
    }

    private Product.ProductBuilder builder(String name, String slug) {
        return Product.builder()
                .name(name)
                .slug(slug)
                .price(new BigDecimal("10.00"))
                .stockType(StockType.AVAILABLE)
                .stockQuantity(1)
                .isCustomOrder(false)
                .isActive(true)
                .category(category);
    }

    private Product save(String name, String slug) {
        return productRepository.saveAndFlush(builder(name, slug).build());
    }

    private Page<ProductResponse> search(String term, UUID categoryId) {
        return service.searchProducts(term, categoryId, PageRequest.of(0, 20));
    }

    private List<String> names(String term) {
        return search(term, null).map(ProductResponse::name).getContent();
    }

    @ParameterizedTest(name = "term [{0}]")
    @ValueSource(strings = {"qzx jarrón", "qzx jarron", "QZX JARRÓN", "  qzx jarrón  "})
    @DisplayName("matching ignores case, accents and surrounding spaces")
    void caseAndAccentInsensitive(String term) {
        save("Qzx Jarrón Azul", "qzx-jarron-azul");

        assertThat(names(term)).containsExactly("Qzx Jarrón Azul");
    }

    @Test
    @DisplayName("matches by slug, as documented")
    void matchesBySlug() {
        save("Qzx Florero", "qzx-pieza-unica");

        assertThat(names("qzx-pieza")).containsExactly("Qzx Florero");
    }

    @ParameterizedTest(name = "wildcard [{0}]")
    @ValueSource(strings = {"%", "_", "qzx%azul", "qzx_taza"})
    @DisplayName("LIKE wildcards are treated as literal text")
    void wildcardsAreLiteral(String term) {
        save("Qzx Taza Azul", "qzx-taza-azul");

        assertThat(names(term)).doesNotContain("Qzx Taza Azul");
    }

    @Test
    @DisplayName("inactive and soft-deleted products are never returned")
    void hiddenProducts() {
        productRepository.saveAndFlush(builder("Qzx Hidden", "qzx-hidden").isActive(false).build());
        Product deleted = save("Qzx Deleted", "qzx-deleted");
        deleted.setDeletedAt(Instant.now());
        productRepository.saveAndFlush(deleted);

        assertThat(names("qzx")).isEmpty();
    }

    @Test
    @DisplayName("the category filter is combined with the term (AND, not OR)")
    void categoryFilter() {
        save("Qzx Plato", "qzx-plato");
        Category other = saveCategory("qzx-other");

        assertThat(search("qzx plato", other.getId())).isEmpty();
        assertThat(search("qzx plato", category.getId())).hasSize(1);
        assertThat(search("qzx nothing", category.getId())).isEmpty();
        assertThat(search("qzx plato", UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("results are ordered by relevance: exact, then prefix, then contains")
    void relevanceOrder() {
        save("Plato con qzxtaza", "plato-con-qzxtaza");
        save("Qzxtaza grande", "qzxtaza-grande");
        save("Qzxtaza", "qzxtaza");

        assertThat(names("qzxtaza")).containsExactly("Qzxtaza", "Qzxtaza grande", "Plato con qzxtaza");
    }

    @Test
    @DisplayName("paginating ties never repeats or loses products")
    void stablePagination() {
        for (int i = 0; i < 7; i++) {
            save("Qzx Cuenco", "qzx-cuenco-" + i);
        }

        List<UUID> seen = new ArrayList<>();
        for (int page = 0; page < 4; page++) {
            service.searchProducts("qzx cuenco", null, PageRequest.of(page, 2))
                    .forEach(product -> seen.add(product.id()));
        }

        assertThat(seen).hasSize(7).doesNotHaveDuplicates();
    }
}
