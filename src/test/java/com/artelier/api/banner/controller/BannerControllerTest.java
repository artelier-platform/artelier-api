package com.artelier.api.banner.controller;

import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.enums.BannerAssetType;
import com.artelier.api.banner.exception.BannerItemNotFoundException;
import com.artelier.api.banner.exception.BannerItemOrderOutOfRangeException;
import com.artelier.api.banner.exception.BannerNotFoundException;
import com.artelier.api.banner.service.BannerService;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.config.JacksonTestConfig;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.shared.exception.ArtelierException;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Consolidated web test suite ({@link WebMvcTest}) for {@link BannerController}.
 *
 * <p>Covers the public HTTP contract ({@code GET /banners}), the admin contract (banner CRUD,
 * items, ordering and multipart upload), Bean Validation wiring and security rules.</p>
 */
@WebMvcTest(BannerController.class)
@Import(JacksonTestConfig.class)
@WithSecurity
@DisplayName("BannerController")
class BannerControllerTest {

    private static final UUID BANNER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID ITEM_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final Instant CREATED_AT = Instant.parse("2026-10-27T10:00:00Z");
    private static final String IMAGE_URL = "https://res.cloudinary.com/artelier/image/upload/bg.jpg";
    private static final String DB_LEAK_TOKEN = "10.0.0.5";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private SessionCacheService sessionCacheService;
    @MockitoBean private BannerService bannerService;

    // ─── Random Data & JSON Fixtures ──────────────────────────────────────────

    /** Controlled random generator that avoids collisions between runs. */
    private static final class RandomData {
        private static final List<String> TITLES = List.of("Summer", "Autumn", "Atelier", "Solstice");

        private static ThreadLocalRandom rng() {
            return ThreadLocalRandom.current();
        }

        static String token(String prefix) {
            return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        }

        static String title() {
            int suffix = rng().nextInt(10, 100);
            return TITLES.get(rng().nextInt(TITLES.size())) + " " + suffix;
        }

        static byte[] sampleBytes() {
            byte[] data = new byte[16];
            rng().nextBytes(data);
            return data;
        }
    }

    /**
     * Manual JSON payload builder, so HTTP validation tests do not depend on the
     * ObjectMapper configuration.
     */
    private static final class BannerTestJson {
        private BannerTestJson() {
        }

        static Map<String, Object> item() {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("sortOrder", 1);
            item.put("title", "Summer");
            item.put("showTitle", true);
            item.put("backgroundImageUrl", IMAGE_URL);
            item.put("backgroundImageCloudinaryId", "artelier/banners/bg");
            item.put("model3dUrl", null);
            item.put("model3dPublicId", null);
            item.put("description", "Handmade pieces");
            item.put("showDescription", true);
            item.put("buttonLabel", "Shop now");
            item.put("buttonUrl", "https://artelier.com/shop");
            item.put("showButton", true);
            return item;
        }

        static Map<String, Object> itemUpdate() {
            Map<String, Object> item = item();
            item.remove("sortOrder");
            return item;
        }

        static Map<String, Object> banner(Boolean isActive, int count) {
            List<Object> items = new ArrayList<>();
            for (int i = 1; i <= count; i++) {
                Map<String, Object> item = item();
                item.put("sortOrder", i);
                items.add(item);
            }
            Map<String, Object> banner = new LinkedHashMap<>();
            if (isActive != null) {
                banner.put("isActive", isActive);
            }
            banner.put("items", items);
            return banner;
        }

        static String write(Object value) {
            if (value == null) {
                return "null";
            }
            if (value instanceof String s) {
                return quote(s);
            }
            if (value instanceof Number || value instanceof Boolean) {
                return value.toString();
            }
            if (value instanceof Map<?, ?> map) {
                StringBuilder sb = new StringBuilder("{");
                boolean first = true;
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    sb.append(quote(String.valueOf(entry.getKey()))).append(':').append(write(entry.getValue()));
                }
                return sb.append('}').toString();
            }
            if (value instanceof Iterable<?> iterable) {
                StringBuilder sb = new StringBuilder("[");
                boolean first = true;
                for (Object element : iterable) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    sb.append(write(element));
                }
                return sb.append(']').toString();
            }
            throw new IllegalArgumentException("Unsupported JSON value: " + value.getClass());
        }

        private static String quote(String s) {
            StringBuilder sb = new StringBuilder("\"");
            for (char c : s.toCharArray()) {
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            sb.append(String.format("\\u%04x", (int) c));
                        } else {
                            sb.append(c);
                        }
                    }
                }
            }
            return sb.append('"').toString();
        }
    }

    private static ItemBannerResponse itemResponse(UUID id, int order, String title) {
        return new ItemBannerResponse(
                id, true, order, title, true,
                IMAGE_URL, "artelier/banners/" + RandomData.token("bg"),
                null, null,
                "Handmade pieces", true,
                "Shop now", "https://artelier.com/shop", true
        );
    }

    private static BannerResponse bannerResponse(UUID id, boolean active, ItemBannerResponse... items) {
        return new BannerResponse(id, active, CREATED_AT, List.of(items));
    }

    private static void assertStandardError(ResultActions actions, HttpStatus status, String message) throws Exception {
        actions.andExpect(status().is(status.value()))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    private static void assertInternalErrorWithoutLeak(ResultActions actions) throws Exception {
        actions.andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Something went wrong"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(content().string(not(containsString(DB_LEAK_TOKEN))));
    }

    // ─── Public Contract & Security (GET /banners) ────────────────────────────

    @Nested
    @DisplayName("GET /banners (public & security)")
    class PublicBanners {

        private void stubOneBanner() {
            ItemBannerResponse item = itemResponse(UUID.randomUUID(), 1, RandomData.title());
            when(bannerService.getActiveBanners())
                    .thenReturn(List.of(bannerResponse(UUID.randomUUID(), true, item)));
        }

        @Test
        @DisplayName("200: anonymous visitor can list active banners (documented as public)")
        void anonymousCanListBanners() throws Exception {
            stubOneBanner();

            mockMvc.perform(get("/banners"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));

            verify(bannerService).getActiveBanners();
        }

        @ParameterizedTest(name = "authenticated {0} can list active banners")
        @ValueSource(strings = {"BUYER", "ADMIN"})
        @DisplayName("200: authenticated users can list active banners")
        void authenticatedCanListBanners(String role) throws Exception {
            stubOneBanner();

            mockMvc.perform(get("/banners").with(user("someone").roles(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1));

            verify(bannerService).getActiveBanners();
        }

        @Test
        @DisplayName("200: maps every banner and item field to the JSON payload")
        void mapsAllFields() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            String title = RandomData.title();
            ItemBannerResponse item = new ItemBannerResponse(
                    itemId, true, 2, title, true,
                    IMAGE_URL, "artelier/banners/bg",
                    "https://res.cloudinary.com/artelier/raw/upload/model.glb", "artelier/banners/model",
                    "Pieces crafted by local artisans", true,
                    "Shop now", "https://artelier-web.vercel.app/products", true
            );
            when(bannerService.getActiveBanners()).thenReturn(List.of(bannerResponse(bannerId, true, item)));

            mockMvc.perform(get("/banners"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Banners retrieved"))
                    .andExpect(jsonPath("$.data[0].id").value(bannerId.toString()))
                    .andExpect(jsonPath("$.data[0].isActive").value(true))
                    .andExpect(jsonPath("$.data[0].createdAt").value(CREATED_AT.toString()))
                    .andExpect(jsonPath("$.data[0].items[0].id").value(itemId.toString()))
                    .andExpect(jsonPath("$.data[0].items[0].sortOrder").value(2))
                    .andExpect(jsonPath("$.data[0].items[0].title").value(title))
                    .andExpect(jsonPath("$.data[0].items[0].model3dPublicId").value("artelier/banners/model"))
                    .andExpect(jsonPath("$.data[0].items[0].showButton").value(true));
        }

        @Test
        @DisplayName("200: keeps the order of banners and items returned by the service")
        void preservesOrdering() throws Exception {
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            when(bannerService.getActiveBanners()).thenReturn(List.of(
                    bannerResponse(first, true, itemResponse(UUID.randomUUID(), 1, "A1"),
                            itemResponse(UUID.randomUUID(), 2, "A2"), itemResponse(UUID.randomUUID(), 3, "A3")),
                    bannerResponse(second, true, itemResponse(UUID.randomUUID(), 1, "B1")),
                    bannerResponse(third, true, itemResponse(UUID.randomUUID(), 1, "C1"),
                            itemResponse(UUID.randomUUID(), 2, "C2"))
            ));

            mockMvc.perform(get("/banners"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(3))
                    .andExpect(jsonPath("$.data[0].id").value(first.toString()))
                    .andExpect(jsonPath("$.data[1].id").value(second.toString()))
                    .andExpect(jsonPath("$.data[2].id").value(third.toString()))
                    .andExpect(jsonPath("$.data[0].items[2].title").value("A3"))
                    .andExpect(jsonPath("$.data[2].items[1].title").value("C2"));
        }

        @Test
        @DisplayName("200: empty result is an empty list inside the standard envelope")
        void emptyListEnvelope() throws Exception {
            when(bannerService.getActiveBanners()).thenReturn(List.of());

            mockMvc.perform(get("/banners"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("delegates once and ignores unknown query parameters")
        void delegatesOnce() throws Exception {
            when(bannerService.getActiveBanners()).thenReturn(List.of());

            mockMvc.perform(get("/banners").param("unknown", RandomData.token("q"))).andExpect(status().isOk());

            verify(bannerService, times(1)).getActiveBanners();
            verifyNoMoreInteractions(bannerService);
        }

        @Test
        @DisplayName("500: unexpected failure without leaking internal details")
        void unexpectedFailure() throws Exception {
            when(bannerService.getActiveBanners())
                    .thenThrow(new IllegalStateException("db down at " + DB_LEAK_TOKEN));

            assertInternalErrorWithoutLeak(mockMvc.perform(get("/banners")));
        }

        @Test
        @DisplayName("ArtelierException keeps its own status and message")
        void artelierExceptionIsTranslated() throws Exception {
            when(bannerService.getActiveBanners()).thenThrow(
                    new ArtelierException("Banners unavailable", HttpStatus.SERVICE_UNAVAILABLE,
                            new RuntimeException("root cause")));

            assertStandardError(
                    mockMvc.perform(get("/banners")),
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Banners unavailable"
            );
        }
    }

    // ─── Admin Contract ───────────────────────────────────────────────────────

    @Nested
    @AutoConfigureMockMvc(addFilters = false)
    @WithMockUser(roles = "ADMIN")
    @DisplayName("admin endpoints contract")
    class AdminContract {

        /** Banner body with two items and no {@code isActive} field. */
        private String bannerBody() {
            return BannerTestJson.write(BannerTestJson.banner(null, 2));
        }

        private String itemBody() {
            return BannerTestJson.write(BannerTestJson.item());
        }

        private String itemUpdateBody() {
            return BannerTestJson.write(BannerTestJson.itemUpdate());
        }

        @Test
        @DisplayName("GET /banners/admin: 200, returns every banner in service order")
        void getAllBanners() throws Exception {
            UUID second = UUID.randomUUID();
            when(bannerService.getAllBanners()).thenReturn(List.of(
                    bannerResponse(BANNER_ID, false, itemResponse(ITEM_ID, 1, "A")),
                    bannerResponse(second, true, itemResponse(UUID.randomUUID(), 1, "B"))
            ));

            mockMvc.perform(get("/banners/admin"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Banners retrieved"))
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].id").value(BANNER_ID.toString()))
                    .andExpect(jsonPath("$.data[0].isActive").value(false))
                    .andExpect(jsonPath("$.data[1].id").value(second.toString()));

            verify(bannerService, times(1)).getAllBanners();
            verify(bannerService, never()).getActiveBanners();
        }

        @Test
        @DisplayName("GET /banners/admin: 200 empty list, 500 without leaks and ArtelierException translation")
        void getAllBannersErrorsAndEmpty() throws Exception {
            when(bannerService.getAllBanners()).thenReturn(List.of());
            mockMvc.perform(get("/banners/admin"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));

            when(bannerService.getAllBanners())
                    .thenThrow(new IllegalStateException("db down at " + DB_LEAK_TOKEN));
            assertInternalErrorWithoutLeak(mockMvc.perform(get("/banners/admin")));

            // doThrow avoids invoking the already-throwing stub while re-stubbing it
            doThrow(new ArtelierException("Banners unavailable", HttpStatus.SERVICE_UNAVAILABLE,
                    new IllegalStateException("internal detail")))
                    .when(bannerService).getAllBanners();
            assertStandardError(
                    mockMvc.perform(get("/banners/admin")),
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Banners unavailable"
            );
        }

        @Test
        @DisplayName("POST /banners: 201 and forwards omitted isActive as null")
        void createBanner() throws Exception {
            when(bannerService.createBanner(any(BannerRequest.class)))
                    .thenReturn(bannerResponse(BANNER_ID, true, itemResponse(ITEM_ID, 1, "Summer")));

            mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON).content(bannerBody()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Banner created"))
                    .andExpect(jsonPath("$.data.id").value(BANNER_ID.toString()));

            ArgumentCaptor<BannerRequest> captor = ArgumentCaptor.forClass(BannerRequest.class);
            verify(bannerService).createBanner(captor.capture());
            BannerRequest sent = captor.getValue();
            assertNull(sent.isActive());
            assertEquals(2, sent.items().size());
            assertEquals("Summer", sent.items().getFirst().title());
        }

        @Test
        @DisplayName("POST /banners: 415 on non-JSON and 400 on malformed/missing body")
        void createBannerBadRequests() throws Exception {
            assertStandardError(
                    mockMvc.perform(post("/banners").contentType(MediaType.TEXT_PLAIN).content("hello")),
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Unsupported media type"
            );
            assertStandardError(
                    mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON).content("{\"items\": [")),
                    HttpStatus.BAD_REQUEST,
                    "Invalid request body. Please check JSON format."
            );
            mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("PATCH /banners/{id}/status: 204, 400/404/405 cases")
        void updateBannerStatusContract() throws Exception {
            mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "false"))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));
            verify(bannerService).updateBannerStatus(BANNER_ID, false);

            assertStandardError(
                    mockMvc.perform(patch("/banners/{id}/status", BANNER_ID)),
                    HttpStatus.BAD_REQUEST,
                    "Missing required parameter 'isActive'"
            );
            assertStandardError(
                    mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "maybe")),
                    HttpStatus.BAD_REQUEST,
                    "Invalid value for parameter 'isActive'"
            );
            mockMvc.perform(patch("/banners/{id}/status", "not-a-uuid").param("isActive", "true"))
                    .andExpect(status().isBadRequest());

            doThrow(BannerNotFoundException.byId(BANNER_ID)).when(bannerService).updateBannerStatus(BANNER_ID, true);
            assertStandardError(
                    mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "true")),
                    HttpStatus.NOT_FOUND,
                    "Banner not found: " + BANNER_ID
            );

            assertStandardError(
                    mockMvc.perform(put("/banners/{id}/status", BANNER_ID).param("isActive", "true")),
                    HttpStatus.METHOD_NOT_ALLOWED,
                    "Method not allowed"
            );
        }

        @Test
        @DisplayName("DELETE /banners/{id}: 204, 404 and 400")
        void deleteBannerContract() throws Exception {
            mockMvc.perform(delete("/banners/{id}", BANNER_ID))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));
            verify(bannerService).deleteBanner(BANNER_ID);

            doThrow(BannerNotFoundException.byId(BANNER_ID)).when(bannerService).deleteBanner(BANNER_ID);
            assertStandardError(
                    mockMvc.perform(delete("/banners/{id}", BANNER_ID)),
                    HttpStatus.NOT_FOUND,
                    "Banner not found: " + BANNER_ID
            );

            mockMvc.perform(delete("/banners/{id}", "123")).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("POST /banners/{id}/items & /position: 201, 400 and 404")
        void addItemsContract() throws Exception {
            when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class)))
                    .thenReturn(itemResponse(ITEM_ID, 3, "Summer"));

            mockMvc.perform(post("/banners/{id}/items", BANNER_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.sortOrder").value(3));
            verify(bannerService, never()).addItem(any(UUID.class), any(ItemBannerRequest.class), anyInt());

            when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class), eq(2)))
                    .thenReturn(itemResponse(ITEM_ID, 2, "Summer"));
            mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID).param("order", "2")
                            .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.sortOrder").value(2));

            assertStandardError(
                    mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(itemBody())),
                    HttpStatus.BAD_REQUEST,
                    "Missing required parameter 'order'"
            );
            assertStandardError(
                    mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID).param("order", "abc")
                            .contentType(MediaType.APPLICATION_JSON).content(itemBody())),
                    HttpStatus.BAD_REQUEST,
                    "Invalid value for parameter 'order'"
            );

            when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class), eq(9)))
                    .thenThrow(BannerItemOrderOutOfRangeException.of(9, 3));
            assertStandardError(
                    mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID).param("order", "9")
                            .contentType(MediaType.APPLICATION_JSON).content(itemBody())),
                    HttpStatus.BAD_REQUEST,
                    "Order must be between 1 and 3 (requested: 9)"
            );
        }

        @Test
        @DisplayName("PUT /banners/{id}/items/{itemId}: 200, 404 (banner & item) and 400")
        void updateItemContract() throws Exception {
            when(bannerService.updateItem(eq(BANNER_ID), eq(ITEM_ID), any(ItemBannerUpdateRequest.class)))
                    .thenReturn(itemResponse(ITEM_ID, 2, "Summer"));

            mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Item updated"));

            when(bannerService.updateItem(eq(BANNER_ID), eq(ITEM_ID), any(ItemBannerUpdateRequest.class)))
                    .thenThrow(BannerItemNotFoundException.of(BANNER_ID, ITEM_ID));
            assertStandardError(
                    mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody())),
                    HttpStatus.NOT_FOUND,
                    "Banner item not found: " + ITEM_ID + " in banner " + BANNER_ID
            );

            mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, "nope")
                            .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody()))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("PATCH /banners/{id}/items/{itemId}/status & /position: 204, 400 and 404")
        void itemStatusAndPositionContract() throws Exception {
            mockMvc.perform(patch("/banners/{id}/items/{itemId}/status", BANNER_ID, ITEM_ID).param("isActive", "false"))
                    .andExpect(status().isNoContent());
            verify(bannerService).updateItemStatus(BANNER_ID, ITEM_ID, false);

            mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":2}"))
                    .andExpect(status().isNoContent());
            verify(bannerService).moveItem(BANNER_ID, ITEM_ID, 2);

            mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":\"first\"}"))
                    .andExpect(status().isBadRequest());

            doThrow(BannerItemOrderOutOfRangeException.of(7, 3)).when(bannerService).moveItem(BANNER_ID, ITEM_ID, 7);
            assertStandardError(
                    mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":7}")),
                    HttpStatus.BAD_REQUEST,
                    "Order must be between 1 and 3 (requested: 7)"
            );
        }

        @Test
        @DisplayName("DELETE /banners/{id}/items/{itemId}: 204, 404 and 400 last item")
        void deleteItemContract() throws Exception {
            mockMvc.perform(delete("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID))
                    .andExpect(status().isNoContent());
            verify(bannerService).deleteItem(BANNER_ID, ITEM_ID);

            doThrow(ArtelierException.badRequest("A banner must keep at least one item"))
                    .when(bannerService).deleteItem(BANNER_ID, ITEM_ID);
            assertStandardError(
                    mockMvc.perform(delete("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)),
                    HttpStatus.BAD_REQUEST,
                    "A banner must keep at least one item"
            );
        }

        @Test
        @DisplayName("POST /banners/upload: 200 (IMAGE & MODEL_3D), 400 and 415")
        void uploadAssetContract() throws Exception {
            byte[] bytes = RandomData.sampleBytes();
            MockMultipartFile imageFile = new MockMultipartFile(
                    "file", "banner.png", MediaType.IMAGE_PNG_VALUE, bytes);
            when(bannerService.uploadAsset(any(MultipartFile.class), eq(BannerAssetType.IMAGE)))
                    .thenReturn(new UploadedAssetResponse("https://res.cloudinary.com/artelier/image/upload/x.png",
                            "artelier/banners/x"));

            mockMvc.perform(multipart("/banners/upload").file(imageFile).param("assetType", "IMAGE"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.publicId").value("artelier/banners/x"));

            ArgumentCaptor<MultipartFile> captor = ArgumentCaptor.forClass(MultipartFile.class);
            verify(bannerService).uploadAsset(captor.capture(), eq(BannerAssetType.IMAGE));
            assertArrayEquals(bytes, captor.getValue().getBytes());

            MockMultipartFile modelFile = new MockMultipartFile(
                    "file", "banner.glb", MediaType.APPLICATION_OCTET_STREAM_VALUE, bytes);
            when(bannerService.uploadAsset(any(MultipartFile.class), eq(BannerAssetType.MODEL_3D)))
                    .thenReturn(new UploadedAssetResponse("https://res.cloudinary.com/artelier/raw/upload/x.glb",
                            "artelier/banners/m"));
            mockMvc.perform(multipart("/banners/upload").file(modelFile).param("assetType", "MODEL_3D"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.publicId").value("artelier/banners/m"));

            mockMvc.perform(multipart("/banners/upload").param("assetType", "IMAGE"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(multipart("/banners/upload").file(imageFile))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(multipart("/banners/upload").file(imageFile).param("assetType", "INVALID"))
                    .andExpect(status().isBadRequest());
            assertStandardError(
                    mockMvc.perform(post("/banners/upload").contentType(MediaType.APPLICATION_JSON).content("{}")),
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Unsupported media type"
            );
        }

        @Test
        @DisplayName("GET unknown banner route: 404 standard envelope")
        void unknownRoute() throws Exception {
            assertStandardError(
                    mockMvc.perform(get("/banners/admin/unknown")),
                    HttpStatus.NOT_FOUND,
                    "Resource not found"
            );
            verifyNoInteractions(bannerService);
        }
    }

    // ─── Request Validation Wiring ────────────────────────────────────────────

    @Nested
    @AutoConfigureMockMvc(addFilters = false)
    @WithMockUser(roles = "ADMIN")
    @DisplayName("request validation over HTTP")
    class ValidationWiring {

        private record Endpoint(String name, Function<String, RequestBuilder> request, boolean isUpdate) {
            @Override
            public @NonNull String toString() {
                return name;
            }
        }

        private record Mutation(String name, Consumer<Map<String, Object>> mutator) {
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
                            true)
            );
        }

        /** The plain HTTP URLs below are intentional: validation must reject them. */
        @SuppressWarnings("HttpUrlsUsage")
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
                    new Mutation("insecure image url",
                            m -> m.put("backgroundImageUrl", "http://res.cloudinary.com/a.jpg")),
                    new Mutation("insecure model url",
                            m -> m.put("model3dUrl", "http://res.cloudinary.com/model.glb")),
                    new Mutation("asset id > 255 chars",
                            m -> m.put("backgroundImageCloudinaryId", "x".repeat(256)))
            );
        }

        @SuppressWarnings("unused")
        static Stream<Arguments> invalidItemPayloads() {
            return itemEndpoints().stream().flatMap(endpoint ->
                    invalidItemMutations().stream().map(mutation -> Arguments.of(endpoint, mutation)));
        }

        @SuppressWarnings("unused")
        static Stream<Arguments> endpoints() {
            return itemEndpoints().stream().map(Arguments::of);
        }

        private static String itemPayload(Endpoint endpoint, Consumer<Map<String, Object>> mutator) {
            Map<String, Object> item = endpoint.isUpdate() ? BannerTestJson.itemUpdate() : BannerTestJson.item();
            mutator.accept(item);
            return BannerTestJson.write(item);
        }

        private int serviceInvocations() {
            return mockingDetails(bannerService).getInvocations().size();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("endpoints")
        @DisplayName("valid item payload reaches service (control)")
        void validItemIsAccepted(Endpoint endpoint) throws Exception {
            mockMvc.perform(endpoint.request().apply(itemPayload(endpoint, m -> { })))
                    .andExpect(status().is2xxSuccessful());

            assertEquals(1, serviceInvocations());
        }

        @ParameterizedTest(name = "{0} / {1}")
        @MethodSource("invalidItemPayloads")
        @DisplayName("invalid item payload returns 400 Validation failed")
        void invalidItemIsRejected(Endpoint endpoint, Mutation mutation) throws Exception {
            mockMvc.perform(endpoint.request().apply(itemPayload(endpoint, mutation.mutator())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data", not(empty())));

            verifyNoInteractions(bannerService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("endpoints")
        @DisplayName("wrongly typed field returns unreadable body 400")
        void wronglyTypedFieldIsRejected(Endpoint endpoint) throws Exception {
            mockMvc.perform(endpoint.request().apply(itemPayload(endpoint, m -> m.put("showTitle", "maybe"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("POST /banners: items cardinality, nested index error and optional isActive")
        void bannerValidationCases() throws Exception {
            Map<String, Object> missingItems = BannerTestJson.banner(true, 1);
            missingItems.remove("items");
            expectBannerRejected(missingItems, "items");

            expectBannerRejected(BannerTestJson.banner(true, 0), "items");
            expectBannerRejected(BannerTestJson.banner(true, 21), "items");

            Map<String, Object> invalidNested = BannerTestJson.banner(true, 2);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> bannerItems = (List<Map<String, Object>>) invalidNested.get("items");
            bannerItems.get(1).put("backgroundImageUrl", null);
            bannerItems.get(1).put("model3dUrl", null);
            expectBannerRejected(invalidNested, "items[1]");

            mockMvc.perform(post("/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(BannerTestJson.write(BannerTestJson.banner(null, 1))))
                    .andExpect(status().isCreated());
            assertTrue(serviceInvocations() >= 1);
        }

        @Test
        @DisplayName("PATCH /banners/{id}/items/{itemId}/position: invalid newOrder values return 400")
        void moveItemInvalidBodies() throws Exception {
            for (String body : List.of("{\"newOrder\":null}", "{\"newOrder\":0}", "{\"newOrder\":-3}", "{}")) {
                mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value("Validation failed"));
            }
            verifyNoInteractions(bannerService);
        }

        private void expectBannerRejected(Map<String, Object> banner, String fieldFragment) throws Exception {
            mockMvc.perform(post("/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(BannerTestJson.write(banner)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[*].field", hasItem(containsString(fieldFragment))));

            verifyNoInteractions(bannerService);
        }
    }
}