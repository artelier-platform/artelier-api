package com.artelier.api.banner.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.banner.service.BannerService;
import com.artelier.api.config.JacksonTestConfig;
import com.artelier.api.config.WithSecurity;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bean Validation wiring of every endpoint that takes a body: an invalid payload must produce a
 * 400 "Validation failed" envelope and the service must never be reached; a valid one must pass.
 *
 * <p>Each rule is already covered in isolation by {@code BannerRequestValidationTest}; this class
 * proves that {@code @Valid} is actually applied on every entry point (create banner, add item,
 * insert item, update item) and that the HTTP error shape is stable. The valid-payload controls
 * make sure a rejection comes from the mutation and not from a broken base payload.</p>
 */
@WebMvcTest(BannerController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(JacksonTestConfig.class)
@WithSecurity
@WithMockUser(roles = "ADMIN")
@DisplayName("BannerController - request validation over HTTP")
class BannerControllerValidationTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    private static final UUID BANNER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID ITEM_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BannerService bannerService;

    // =========================
    // FIXTURES
    // =========================

    private record Endpoint(String name, Function<String, RequestBuilder> request, boolean isUpdate) {
        @Override
        public @NonNull String toString() {
            return name;
        }
    }

    private record Mutation(String name, Consumer<Map<String, Object>> change) {
        @Override
        public @NonNull String toString() {
            return name;
        }
    }

    private static List<Endpoint> itemEndpoints() {
        return List.of(
                new Endpoint("POST /banners/{id}/items",
                        body -> post("/banners/{id}/items", BANNER_ID)
                                .contentType(MediaType.APPLICATION_JSON).content(body),
                        false),
                new Endpoint("POST /banners/{id}/items/position",
                        body -> post("/banners/{id}/items/position", BANNER_ID).param("order", "1")
                                .contentType(MediaType.APPLICATION_JSON).content(body),
                        false),
                new Endpoint("PUT /banners/{id}/items/{itemId}",
                        body -> put("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)
                                .contentType(MediaType.APPLICATION_JSON).content(body),
                        true));
    }

    private static List<Mutation> invalidItemMutations() {
        return List.of(
                new Mutation("no background source", m -> {
                    m.put("backgroundImageUrl", null);
                    m.put("model3dUrl", null);
                }),
                new Mutation("showTitle without title", m -> {
                    m.put("showTitle", true);
                    m.put("title", null);
                }),
                new Mutation("showDescription without description", m -> {
                    m.put("showDescription", true);
                    m.put("description", null);
                }),
                new Mutation("showButton without url", m -> {
                    m.put("showButton", true);
                    m.put("buttonUrl", null);
                }),
                new Mutation("title of 121 characters", m -> m.put("title", "x".repeat(121))),
                new Mutation("javascript: button url", m -> m.put("buttonUrl", "javascript:alert(1)")),
                new Mutation("http:// image url (not https)",
                        m -> m.put("backgroundImageUrl", "http://res.cloudinary.com/a.jpg")),
                new Mutation("http:// model url (not https)",
                        m -> m.put("model3dUrl", "http://res.cloudinary.com/model.glb")),
                new Mutation("Cloudinary id of 256 characters",
                        m -> m.put("backgroundImageCloudinaryId", "x".repeat(256))));
    }

    static Stream<Arguments> invalidItemPayloads() {
        return itemEndpoints().stream().flatMap(endpoint ->
                invalidItemMutations().stream().map(mutation -> Arguments.of(endpoint, mutation)));
    }

    static Stream<Arguments> endpoints() {
        return itemEndpoints().stream().map(Arguments::of);
    }

    private static String itemPayload(Endpoint endpoint, Consumer<Map<String, Object>> change) {
        Map<String, Object> item = endpoint.isUpdate() ? BannerTestJson.itemUpdate() : BannerTestJson.item();
        change.accept(item);
        return BannerTestJson.write(item);
    }

    private int serviceInvocations() {
        return mockingDetails(bannerService).getInvocations().size();
    }

    // =========================
    // ITEM ENDPOINTS
    // =========================

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("A valid item payload is accepted (control)")
    void validItemIsAccepted(Endpoint endpoint) throws Exception {
        mockMvc.perform(endpoint.request().apply(itemPayload(endpoint, m -> { })))
                .andExpect(status().is2xxSuccessful());

        assertEquals(1, serviceInvocations(), "the service must be called exactly once for a valid payload");
    }

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("invalidItemPayloads")
    @DisplayName("An invalid item payload is rejected with 400 'Validation failed' and never reaches the service")
    void invalidItemIsRejected(Endpoint endpoint, Mutation mutation) throws Exception {
        mockMvc.perform(endpoint.request().apply(itemPayload(endpoint, mutation.change())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data", not(empty())))
                .andExpect(jsonPath("$.data[0].field").isNotEmpty())
                .andExpect(jsonPath("$.data[0].message").isNotEmpty());

        verifyNoInteractions(bannerService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("A wrongly typed field (string where a boolean is expected) is rejected as an unreadable body")
    void wronglyTypedFieldIsRejected(Endpoint endpoint) throws Exception {
        mockMvc.perform(endpoint.request().apply(itemPayload(endpoint, m -> m.put("showTitle", "maybe"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/{id}/items - a non-numeric sortOrder is rejected as an unreadable body")
    void nonNumericSortOrderIsRejected() throws Exception {
        String body = itemPayload(itemEndpoints().getFirst(), m -> m.put("sortOrder", "first"));

        mockMvc.perform(post("/banners/{id}/items", BANNER_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/{id}/items - sortOrder 0 is rejected as validation failure")
    void sortOrderZeroIsRejected() throws Exception {
        String body = itemPayload(itemEndpoints().getFirst(), m -> m.put("sortOrder", 0));

        mockMvc.perform(post("/banners/{id}/items", BANNER_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.data[*].field", hasItem(containsString("sortOrder"))));

        verifyNoInteractions(bannerService);
    }

    // =========================
    // POST /banners
    // =========================

    private void expectBannerRejected(Map<String, Object> banner, String fieldFragment) throws Exception {
        mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON).content(BannerTestJson.write(banner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.data[*].field", hasItem(containsString(fieldFragment))));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners - 'items' is required")
    void bannerWithoutItems() throws Exception {
        Map<String, Object> banner = BannerTestJson.banner(true, 1);
        banner.remove("items");

        expectBannerRejected(banner, "items");
    }

    @Test
    @DisplayName("POST /banners - an empty item list is rejected")
    void bannerWithEmptyItems() throws Exception {
        Map<String, Object> banner = BannerTestJson.banner(true, 0);

        expectBannerRejected(banner, "items");
    }

    @Test
    @DisplayName("POST /banners - more than 20 items is rejected")
    void bannerWithTooManyItems() throws Exception {
        Map<String, Object> banner = BannerTestJson.banner(true, 21);

        expectBannerRejected(banner, "items");
    }

    @Test
    @DisplayName("POST /banners - an invalid nested item is reported under its index")
    void bannerWithInvalidNestedItem() throws Exception {
        Map<String, Object> banner = BannerTestJson.banner(true, 2);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) banner.get("items");
        items.get(1).put("backgroundImageUrl", null);
        items.get(1).put("model3dUrl", null);

        expectBannerRejected(banner, "items[1]");
    }

    @Test
    @DisplayName("POST /banners - a valid banner payload reaches the service (control)")
    void validBannerIsAccepted() throws Exception {
        mockMvc.perform(post("/banners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BannerTestJson.write(BannerTestJson.banner(true, 2))))
                .andExpect(status().isCreated());

        assertEquals(1, serviceInvocations(), "the service must be called exactly once for a valid payload");
    }

    @Test
    @DisplayName("POST /banners - isActive is optional (null is forwarded to the service)")
    void bannerIsActiveOptional() throws Exception {
        mockMvc.perform(post("/banners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BannerTestJson.write(BannerTestJson.banner(null, 1))))
                .andExpect(status().isCreated());

        assertEquals(1, serviceInvocations());
    }
}