package com.artelier.api.catalog.controller;

import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.config.WithSecurity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Adversarial tests for the HTTP layer of GET /products/search.
 */
@WebMvcTest(ProductController.class)
@WithSecurity
@DisplayName("GET /products/search")
class ProductSearchControllerTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    @MockitoBean
    private ProductService productService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("400 - a missing term is a client error, never a 500")
    void missingTerm() throws Exception {
        mockMvc.perform(get("/products/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(productService);
    }

    @ParameterizedTest(name = "categoryId [{0}]")
    @ValueSource(strings = {"abc", "123", "null", "550e8400-e29b-41d4-a716", "' OR 1=1 --"})
    @DisplayName("400 - a malformed categoryId never reaches the service")
    void malformedCategoryId(String categoryId) throws Exception {
        mockMvc.perform(get("/products/search").param("term", "mug").param("categoryId", categoryId))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(productService);
    }

    @ParameterizedTest(name = "term [{0}]")
    @ValueSource(strings = {"%", "_", "\\", "' OR '1'='1", "'; DROP TABLE products; --",
            "<script>alert(1)</script>", "cerámica ñandú", "🏺"})
    @DisplayName("200 - hostile and unicode terms reach the service unaltered")
    void hostileTerms(String term) throws Exception {
        when(productService.searchProducts(eq(term), isNull(), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/products/search").param("term", term))
                .andExpect(status().isOk());

        verify(productService).searchProducts(eq(term), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("500 - internal details never leak")
    void unexpectedFailure() throws Exception {
        when(productService.searchProducts(any(), any(), any(Pageable.class)))
                .thenThrow(new IllegalStateException("jdbc:postgresql://10.0.0.5 refused"));

        mockMvc.perform(get("/products/search").param("term", "mug"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(not(containsString("10.0.0.5"))));
    }
}