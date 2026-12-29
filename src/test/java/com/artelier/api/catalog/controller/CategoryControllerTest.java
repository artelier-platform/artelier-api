package com.artelier.api.catalog.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.service.CategoryService;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CategoryController.class)
@WithSecurity
@DisplayName("CategoryController")
class CategoryControllerTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryService categoryService;

    private static CategoryResponse category(UUID id, String name, String slug, String description) {
        return new CategoryResponse(id, name, slug, description);
    }

    @Nested
    @DisplayName("GET /categories")
    class GetAll {

        @Test
        @DisplayName("200 – anonymous visitor gets every field in the standard envelope")
        void mapsAllFields() throws Exception {
            UUID ceramicsId = UUID.randomUUID();
            UUID jewelryId = UUID.randomUUID();
            when(categoryService.getAll()).thenReturn(List.of(
                    category(ceramicsId, "Ceramics", "ceramics", "Handmade ceramic products"),
                    category(jewelryId, "Jewelry", "jewelry", "Handcrafted necklaces and rings")));

            mockMvc.perform(get("/categories"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Categories fetched"))
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].id").value(ceramicsId.toString()))
                    .andExpect(jsonPath("$.data[0].name").value("Ceramics"))
                    .andExpect(jsonPath("$.data[0].slug").value("ceramics"))
                    .andExpect(jsonPath("$.data[0].description").value("Handmade ceramic products"))
                    .andExpect(jsonPath("$.data[1].id").value(jewelryId.toString()))
                    .andExpect(jsonPath("$.data[1].slug").value("jewelry"));
        }

        @Test
        @DisplayName("200 – keeps the order returned by the service")
        void preservesOrdering() throws Exception {
            when(categoryService.getAll()).thenReturn(List.of(
                    category(UUID.randomUUID(), "Textiles", "textiles", null),
                    category(UUID.randomUUID(), "Ceramics", "ceramics", null),
                    category(UUID.randomUUID(), "Jewelry", "jewelry", null)));

            mockMvc.perform(get("/categories"))
                    .andExpect(jsonPath("$.data[0].slug").value("textiles"))
                    .andExpect(jsonPath("$.data[1].slug").value("ceramics"))
                    .andExpect(jsonPath("$.data[2].slug").value("jewelry"));
        }

        @Test
        @DisplayName("200 – a category without description is returned without that field")
        void categoryWithoutDescription() throws Exception {
            when(categoryService.getAll()).thenReturn(List.of(category(UUID.randomUUID(), "Ceramics", "ceramics", null)));

            mockMvc.perform(get("/categories"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].slug").value("ceramics"))
                    .andExpect(jsonPath("$.data[0].description").doesNotExist());
        }

        @Test
        @DisplayName("200 – no categories: success with an empty array, not an error")
        void emptyList() throws Exception {
            when(categoryService.getAll()).thenReturn(List.of());

            mockMvc.perform(get("/categories"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("delegates exactly once to the service and ignores unknown query parameters")
        void delegatesOnce() throws Exception {
            when(categoryService.getAll()).thenReturn(List.of());

            mockMvc.perform(get("/categories").param("unknown", "value")).andExpect(status().isOk());

            verify(categoryService, times(1)).getAll();
            verifyNoMoreInteractions(categoryService);
        }

        @Test
        @DisplayName("500 – unexpected failure: generic message, internal details never leak")
        void unexpectedFailure() throws Exception {
            when(categoryService.getAll()).thenThrow(new IllegalStateException("db down at 10.0.0.5"));

            mockMvc.perform(get("/categories"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Something went wrong"))
                    .andExpect(jsonPath("$.data").doesNotExist())
                    .andExpect(content().string(org.hamcrest.Matchers.not(containsString("10.0.0.5"))));
        }

        @Test
        @DisplayName("an ArtelierException keeps its own status and message")
        void artelierExceptionIsTranslated() throws Exception {
            when(categoryService.getAll())
                    .thenThrow(new ArtelierException("Catalog unavailable", HttpStatus.SERVICE_UNAVAILABLE));

            mockMvc.perform(get("/categories"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Catalog unavailable"));
        }

        @ParameterizedTest(name = "authenticated {0} can list categories")
        @ValueSource(strings = {"BUYER", "ADMIN"})
        @DisplayName("200 – authenticated users can list categories too")
        void authenticatedCanList(String role) throws Exception {
            when(categoryService.getAll()).thenReturn(List.of());

            mockMvc.perform(get("/categories")
                            .with(org.springframework.security.test.web.servlet.request
                                    .SecurityMockMvcRequestPostProcessors.user("someone").roles(role)))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("routing")
    class Routing {

        @Test
        @DisplayName("404 – an unknown nested path is a 404 envelope, not a 500")
        void unknownSubPath() throws Exception {
            mockMvc.perform(get("/categories/a/b"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }

        @ParameterizedTest(name = "ADMIN {0} /categories -> 405")
        @CsvSource({"PUT", "DELETE", "PATCH"})
        @WithMockUser(roles = "ADMIN")
        @DisplayName("405 – unsupported methods on the collection route /categories")
        void unsupportedMethod(String method) throws Exception {
            mockMvc.perform(request(HttpMethod.valueOf(method), "/categories"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }
    }
}