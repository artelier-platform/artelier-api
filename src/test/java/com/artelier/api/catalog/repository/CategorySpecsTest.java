package com.artelier.api.catalog.repository;

import com.artelier.api.auth.bootstrap.OwnerBootstrap;
import com.artelier.api.config.PostgresTestConfig;
import com.artelier.api.catalog.entity.Category;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link CategorySpecs} against a real PostgreSQL.
 */
@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false"
})
@Import(PostgresTestConfig.class)
@Transactional
@DisplayName("CategorySpecs")
class CategorySpecsTest {

    /** Replaced by a mock so that starting the context never sends the OWNER email. */
    @MockitoBean
    private OwnerBootstrap ownerBootstrap;

    @Autowired
    private CategoryRepository categoryRepository;

    @Test
    @DisplayName("matches name or slug ignoring case and accents")
    void matchesNameOrSlug() {
        Category entity = new Category();
        entity.setName("Qzx Cerámica");
        entity.setSlug("pieza-qzx-oculta");
        categoryRepository.saveAndFlush(entity);

        assertThat(categoryRepository.findAll(CategorySpecs.nameContains("QZX CERAMICA"))).hasSize(1);
        assertThat(categoryRepository.findAll(CategorySpecs.nameContains("qzx-oculta"))).hasSize(1);
        assertThat(categoryRepository.findAll(CategorySpecs.nameContains("qzx-nada"))).isEmpty();
    }
}
