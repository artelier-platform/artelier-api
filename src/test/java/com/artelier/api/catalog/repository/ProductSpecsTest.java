package com.artelier.api.catalog.repository;

import com.artelier.api.auth.bootstrap.OwnerBootstrap;
import com.artelier.api.config.PostgresTestConfig;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Adversarial tests for {@link ProductSpecs} against a real PostgreSQL.
 * Every name carries the "qzx" marker to stay isolated from seeded data.
 */
@SuppressWarnings("SpellCheckingInspection")
@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false"
})
@Import(PostgresTestConfig.class)
@Transactional
@DisplayName("ProductSpecs")
class ProductSpecsTest {

    /** Replaced by a mock so that starting the context never sends the OWNER email. */
    @MockitoBean
    private OwnerBootstrap ownerBootstrap;

    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;

    private Category category;

    @BeforeEach
    void setUp() {
        category = saveCategory("qzx-specs");
    }

    private Category saveCategory(String slug) {
        Category entity = new Category();
        entity.setName(slug);
        entity.setSlug(slug);
        return categoryRepository.save(entity);
    }

    private Product save(String name, String slug, String price, boolean active) {
        return productRepository.saveAndFlush(Product.builder()
                .name(name)
                .slug(slug)
                .price(new BigDecimal(price))
                .stockType(StockType.AVAILABLE)
                .stockQuantity(1)
                .isCustomOrder(false)
                .isActive(active)
                .category(category)
                .build());
    }

    private Product save(String name, String slug) {
        return save(name, slug, "10.00", true);
    }

    /** Runs the spec restricted to the test category and returns the matching names. */
    private List<String> names(Specification<Product> spec) {
        return productRepository.findAll(ProductSpecs.hasCategory(category.getId()).and(spec)).stream()
                .map(Product::getName)
                .toList();
    }

    private Page<Product> ranked(String term, Pageable pageable) {
        Specification<Product> spec = ProductSpecs.hasCategory(category.getId())
                .and(ProductSpecs.nameContains(term))
                .and(ProductSpecs.orderByRelevance(term));
        return productRepository.findAll(spec, pageable);
    }

    @ParameterizedTest(name = "term [{0}]")
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n"})
    @DisplayName("nameContains: a blank term filters nothing, so callers must reject it")
    void blankTermMatchesEverything(String term) {
        save("Qzx Uno", "qzx-uno");
        save("Qzx Dos", "qzx-dos");

        assertThat(names(ProductSpecs.nameContains(term)))
                .containsExactlyInAnyOrder("Qzx Uno", "Qzx Dos");
    }

    @Test
    @DisplayName("nameContains: name OR slug, without duplicating a product that matches both")
    void matchesNameOrSlug() {
        save("Qzx Ambos", "qzx-ambos");
        save("Qzx Florero", "pieza-oculta");

        assertThat(names(ProductSpecs.nameContains("qzx"))).containsExactlyInAnyOrder("Qzx Ambos", "Qzx Florero");
        assertThat(names(ProductSpecs.nameContains("pieza-oculta"))).containsExactly("Qzx Florero");
    }

    @ParameterizedTest(name = "term [{0}]")
    @ValueSource(strings = {"%", "_", "\\", "q_x", "qzx%taza", "' OR '1'='1"})
    @DisplayName("nameContains: wildcards and injection attempts are literal text")
    void hostileTermsAreLiteral(String term) {
        save("Qzx Taza", "qzx-taza");

        assertThat(names(ProductSpecs.nameContains(term))).isEmpty();
    }

    @Test
    @DisplayName("isActive and hasCategory: exclude inactive products and other categories")
    void filters() {
        save("Qzx Visible", "qzx-visible");
        save("Qzx Oculto", "qzx-oculto", "10.00", false);
        Category other = saveCategory("qzx-specs-other");

        assertThat(names(ProductSpecs.isActive())).containsExactly("Qzx Visible");
        assertThat(productRepository.findAll(ProductSpecs.hasCategory(other.getId()))).isEmpty();
        assertThat(productRepository.findAll(ProductSpecs.hasCategory(UUID.randomUUID()))).isEmpty();
        assertThat(names(ProductSpecs.hasCategory(null))).hasSize(2);
    }

    @Test
    @DisplayName("hasActive: true, false or null (both states)")
    void activeFilter() {
        save("Qzx Visible", "qzx-visible");
        save("Qzx Oculto", "qzx-oculto", "10.00", false);

        assertThat(names(ProductSpecs.hasActive(true))).containsExactly("Qzx Visible");
        assertThat(names(ProductSpecs.hasActive(false))).containsExactly("Qzx Oculto");
        assertThat(names(ProductSpecs.hasActive(null))).hasSize(2);
    }

    @Test
    @DisplayName("orderByRelevance: exact, prefix, then substring, even against creation order")
    void relevanceOrder() {
        save("Qzxtaza", "a");
        save("Qzxtaza grande", "b");
        save("Plato con qzxtaza", "c");

        assertThat(ranked("QZXTAZA", PageRequest.of(0, 20)))
                .extracting(Product::getName)
                .containsExactly("Qzxtaza", "Qzxtaza grande", "Plato con qzxtaza");
    }

    @Test
    @DisplayName("orderByRelevance: escaped characters still count as an exact match")
    void relevanceWithWildcardCharacters() {
        save("Qzx 100%", "a");
        save("Qzx 100% barro", "b");

        assertThat(ranked("qzx 100%", PageRequest.of(0, 20)))
                .extracting(Product::getName)
                .containsExactly("Qzx 100%", "Qzx 100% barro");
    }

    @Test
    @DisplayName("orderByRelevance: the count query is not broken by the ordering")
    void countQuery() {
        save("Qzx Uno", "a");
        save("Qzx Dos", "b");
        save("Qzx Tres", "c");

        Page<Product> page = ranked("qzx", PageRequest.of(0, 1));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("orderByRelevance: an explicit sort in the pageable replaces relevance")
    void explicitSortWins() {
        save("Qzx", "a", "30.00", true);
        save("Qzx barato", "b", "5.00", true);

        assertThat(ranked("qzx", PageRequest.of(0, 20, Sort.by("price"))))
                .extracting(Product::getName)
                .containsExactly("Qzx barato", "Qzx");
    }
}
