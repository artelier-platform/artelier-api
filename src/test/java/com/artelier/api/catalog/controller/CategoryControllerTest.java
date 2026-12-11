package com.artelier.api.catalog.controller;

import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.exception.DuplicateSlugException;
import com.artelier.api.catalog.service.CategoryService;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CategoryController.class)
@WithSecurity
@DisplayName("CategoryController")
class CategoryControllerTest {

    private static final String SOURCE = "com.artelier.api.catalog.controller.CategoryControllerTest#";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryService categoryService;

    private static CategoryResponse category(UUID id, String name, String slug, String description) {
        return new CategoryResponse(id, name, slug, description);
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String body(String name, String description) {
        return "{\"name\":" + quoted(name) + ",\"description\":" + quoted(description) + "}";
    }

    private static final String VALID_BODY = body("Ceramics", "Handmade ceramic products");

    @SuppressWarnings("unused")
    static Stream<Arguments> invalidPayloads() {
        return Stream.of(
                arguments("missing name", "{}", "name"),
                arguments("null name", body(null, null), "name"),
                arguments("blank name", body("   ", null), "name"),
                arguments("empty name", body("", null), "name"),
                arguments("name over 100 chars", body("a".repeat(101), null), "name"),
                arguments("description over 500 chars", body("Ceramics", "d".repeat(501)), "description")
        );
    }

    @SuppressWarnings("unused")
    static Stream<Arguments> validBoundaryPayloads() {
        return Stream.of(
                arguments("name of exactly 100 chars", body("a".repeat(100), null)),
                arguments("description of exactly 500 chars", body("Ceramics", "d".repeat(500))),
                arguments("null description", body("Ceramics", null)),
                arguments("description omitted", "{\"name\":\"Ceramics\"}")
        );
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
    @DisplayName("POST /categories")
    class Create {

        @Test
        @DisplayName("201 – ADMIN creates a category: the payload reaches the service untouched and the result is returned")
        @WithMockUser(roles = "ADMIN")
        void adminCreates() throws Exception {
            UUID id = UUID.randomUUID();
            when(categoryService.create(any(CategoryRequest.class)))
                    .thenReturn(category(id, "Ceramics", "ceramics", "Handmade ceramic products"));

            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isCreated())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Category created"))
                    .andExpect(jsonPath("$.data.id").value(id.toString()))
                    .andExpect(jsonPath("$.data.name").value("Ceramics"))
                    .andExpect(jsonPath("$.data.slug").value("ceramics"))
                    .andExpect(jsonPath("$.data.description").value("Handmade ceramic products"));

            ArgumentCaptor<CategoryRequest> captor = ArgumentCaptor.forClass(CategoryRequest.class);
            verify(categoryService, times(1)).create(captor.capture());
            verifyNoMoreInteractions(categoryService);
            assertThat(captor.getValue())
                    .isEqualTo(new CategoryRequest("Ceramics", "Handmade ceramic products"));
        }

        @Test
        @DisplayName("201 – a slug sent by the client is ignored: the server derives it from the name")
        @WithMockUser(roles = "ADMIN")
        void clientSlugIsIgnored() throws Exception {
            when(categoryService.create(any(CategoryRequest.class)))
                    .thenReturn(category(UUID.randomUUID(), "Ceramics", "ceramics", null));

            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Ceramics\",\"slug\":\"hacked-slug\"}"))
                    .andExpect(status().isCreated());

            ArgumentCaptor<CategoryRequest> captor = ArgumentCaptor.forClass(CategoryRequest.class);
            verify(categoryService).create(captor.capture());
            assertThat(captor.getValue()).isEqualTo(new CategoryRequest("Ceramics", null));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(SOURCE + "validBoundaryPayloads")
        @WithMockUser(roles = "ADMIN")
        @DisplayName("201 – boundary values that are valid")
        void boundaryValuesAreAccepted(String label, String json) throws Exception {
            when(categoryService.create(any(CategoryRequest.class)))
                    .thenReturn(category(UUID.randomUUID(), "x", "x", null));

            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isCreated());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(SOURCE + "invalidPayloads")
        @WithMockUser(roles = "ADMIN")
        @DisplayName("400 – invalid payload: validation errors name the offending field, the service is never called")
        void invalidPayload(String label, String json, String field) throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[*].field").value(hasItem(field)));

            verifyNoInteractions(categoryService);
        }

        @Test
        @DisplayName("400 – malformed JSON never reaches the service")
        @WithMockUser(roles = "ADMIN")
        void malformedJson() throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }

        @Test
        @DisplayName("400 – empty body never reaches the service")
        @WithMockUser(roles = "ADMIN")
        void emptyBody() throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }

        @Test
        @DisplayName("415 – a non-JSON content type is rejected")
        @WithMockUser(roles = "ADMIN")
        void unsupportedMediaType() throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.TEXT_PLAIN).content(VALID_BODY))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }

        @Test
        @DisplayName("409 – slug already in use: conflict envelope")
        @WithMockUser(roles = "ADMIN")
        void duplicatedSlug() throws Exception {
            when(categoryService.create(any(CategoryRequest.class))).thenThrow(DuplicateSlugException.of("ceramics"));

            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(containsString("Slug already in use")))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("500 – unexpected failure: generic message")
        @WithMockUser(roles = "ADMIN")
        void unexpectedFailure() throws Exception {
            when(categoryService.create(any(CategoryRequest.class))).thenThrow(new IllegalStateException("boom"));

            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Something went wrong"));
        }

        @Test
        @DisplayName("401 – anonymous POST is rejected and never reaches the service")
        void anonymousIsRejected() throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }

        @Test
        @DisplayName("403 – a BUYER cannot create categories and never reaches the service")
        @WithMockUser(roles = "BUYER")
        void buyerIsForbidden() throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(categoryService);
        }

        @Test
        @DisplayName("401 – anonymous with an INVALID body is told to authenticate, not shown validation details")
        void anonymousInvalidBodyIsUnauthorized() throws Exception {
            mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(categoryService);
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