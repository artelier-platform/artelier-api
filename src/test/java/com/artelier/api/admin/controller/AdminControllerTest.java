package com.artelier.api.admin.controller;

import java.time.LocalDate;
import com.artelier.api.order.service.OrderService;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.dto.response.AdminOrderResponse;
import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.enums.BannerAssetType;
import com.artelier.api.banner.service.BannerService;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.service.CategoryService;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.service.CustomOrderService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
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
 * Web MVC slice tests for {@link AdminController} covering role-based access
 * control, request validation, and endpoint delegation.
 */
@WebMvcTest(AdminController.class)
@WithSecurity
@DisplayName("AdminController")
class AdminControllerTest {

    private static final String ADMIN = "ADMIN";

    private static final String ITEM_UPDATE_JSON = """
            {
              "title": "Updated artwork",
              "showTitle": true,
              "backgroundImageUrl": "https://res.cloudinary.com/demo/image/upload/banner.jpg",
              "backgroundImageCloudinaryId": "artelier/banners/banner",
              "model3dUrl": null,
              "model3dPublicId": null,
              "description": null,
              "showDescription": false,
              "buttonLabel": null,
              "buttonUrl": null,
              "showButton": false
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SessionCacheService sessionCacheService;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private BannerService bannerService;

    @MockitoBean
    private CategoryService categoryService;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private CustomOrderService customOrderService;

    @MockitoBean
    private OrderService orderService;

    // -------------------------------------------------------------------------
    // Security & authorization matrix
    // -------------------------------------------------------------------------

    static Stream<Arguments> allEndpoints() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        return Stream.of(
                ep("PATCH /admin/users/{id}/ban", () -> patch("/admin/users/{id}/ban", a)),
                ep("PATCH /admin/users/{id}/unban", () -> patch("/admin/users/{id}/unban", a)),
                ep("GET /admin/users", () -> get("/admin/users")),
                ep("GET /admin/banners", () -> get("/admin/banners")),
                ep("POST /admin/banners/uploads", () -> post("/admin/banners/uploads")),
                ep("POST /admin/banners", () -> post("/admin/banners")),
                ep("PATCH /admin/banners/{id}/status", () -> patch("/admin/banners/{id}/status", a)),
                ep("DELETE /admin/banners/{id}", () -> delete("/admin/banners/{id}", a)),
                ep("POST /admin/banners/{id}/items", () -> post("/admin/banners/{id}/items", a)),
                ep("POST /admin/banners/{id}/items/{order}", () -> post("/admin/banners/{id}/items/{o}", a, 1)),
                ep("PUT /admin/banners/{id}/items/{itemId}", () -> put("/admin/banners/{id}/items/{i}", a, b)),
                ep("PATCH /admin/banners/{id}/items/{itemId}/status",
                        () -> patch("/admin/banners/{id}/items/{i}/status", a, b)),
                ep("PATCH /admin/banners/{id}/items/{itemId}/position",
                        () -> patch("/admin/banners/{id}/items/{i}/position", a, b)),
                ep("DELETE /admin/banners/{id}/items/{itemId}",
                        () -> delete("/admin/banners/{id}/items/{i}", a, b)),
                ep("GET /admin/categories", () -> get("/admin/categories")),
                ep("POST /admin/categories", () -> post("/admin/categories")),
                ep("PATCH /admin/products/{id}/toggle", () -> patch("/admin/products/{id}/toggle", a)),
                ep("DELETE /admin/products/{id}", () -> delete("/admin/products/{id}", a)),
                ep("DELETE /admin/products/{productId}/images/{imageId}",
                        () -> delete("/admin/products/{productId}/images/{imageId}", a, b)),
                ep("PUT /admin/products/{id}", () -> put("/admin/products/{id}", a)),
                ep("POST /admin/products", () -> post("/admin/products")),
                ep("GET /admin/products", () -> get("/admin/products")),
                ep("GET /admin/orders", () -> get("/admin/orders")),
                ep("GET /admin/orders/{id}", () -> get("/admin/orders/{id}", a)),
                ep("PATCH /admin/orders/{id}/ship", () -> patch("/admin/orders/{id}/ship", a)),
                ep("GET /admin/custom-orders", () -> get("/admin/custom-orders")),
                ep("GET /admin/custom-orders/{id}", () -> get("/admin/custom-orders/{id}", a)),
                ep("PATCH /admin/custom-orders/{id}/status",
                        () -> patch("/admin/custom-orders/{id}/status", a))
        );
    }

    private static Arguments ep(String name, Supplier<MockHttpServletRequestBuilder> request) {
        return Arguments.of(name, request);
    }

    @ParameterizedTest(name = "401 unauthenticated – {0}")
    @MethodSource("allEndpoints")
    @DisplayName("401 – unauthenticated requests are rejected")
    void unauthenticated_isRejected(String name, Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get())
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService, bannerService, categoryService, productService,
                customOrderService, orderService);
    }

    @ParameterizedTest(name = "403 BUYER role – {0}")
    @MethodSource("allEndpoints")
    @WithMockUser(roles = "BUYER")
    @DisplayName("403 – users without the ADMIN role are rejected")
    void nonAdmin_isForbidden(String name, Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get())
                .andExpect(status().isForbidden());

        verifyNoInteractions(userService, bannerService, categoryService, productService,
                customOrderService, orderService);
    }

    // -------------------------------------------------------------------------
    // Users
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("PATCH /admin/users/{id}/ban")
    class BanUser {

        @Test
        @DisplayName("200 – admin bans a user successfully")
        @WithMockUser(roles = ADMIN)
        void banUser_success() throws Exception {
            UUID id = UUID.randomUUID();
            doNothing().when(userService).suspend(id);

            mockMvc.perform(patch("/admin/users/{id}/ban", id).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("User banned"))
                    .andExpect(jsonPath("$.data").doesNotExist());

            verify(userService).suspend(id);
        }

        @Test
        @DisplayName("400 – malformed UUID")
        @WithMockUser(roles = ADMIN)
        void banUser_invalidUuid() throws Exception {
            mockMvc.perform(patch("/admin/users/{id}/ban", "not-a-uuid"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'id'"));

            verifyNoInteractions(userService);
        }
    }

    @Nested
    @DisplayName("PATCH /admin/users/{id}/unban")
    class UnbanUser {

        @Test
        @DisplayName("200 – admin unbans a user successfully")
        @WithMockUser(roles = ADMIN)
        void unbanUser_success() throws Exception {
            UUID id = UUID.randomUUID();
            doNothing().when(userService).activate(id);

            mockMvc.perform(patch("/admin/users/{id}/unban", id).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("User unbanned"))
                    .andExpect(jsonPath("$.data").doesNotExist());

            verify(userService).activate(id);
        }
    }

    @Nested
    @DisplayName("GET /admin/users")
    class ListUsers {

        @Test
        @DisplayName("200 – uses page=0 and size=20 by default")
        @WithMockUser(roles = ADMIN)
        void listUsers_defaults() throws Exception {
            when(userService.listUsers(null, null, null, 0, 20)).thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/users"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Users retrieved"))
                    .andExpect(jsonPath("$.data.content").isArray());

            verify(userService).listUsers(null, null, null, 0, 20);
        }

        @Test
        @DisplayName("200 – respects the provided page and size")
        @WithMockUser(roles = ADMIN)
        void listUsers_customParams() throws Exception {
            when(userService.listUsers(null, null, null, 2, 50)).thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/users").param("page", "2").param("size", "50"))
                    .andExpect(status().isOk());

            verify(userService).listUsers(null, null, null, 2, 50);
        }

        @Test
        @DisplayName("200 – passes search, role and status to the service")
        @WithMockUser(roles = ADMIN)
        void listUsers_filters() throws Exception {
            when(userService.listUsers("ana", Role.BUYER, UserStatus.SUSPENDED, 0, 20))
                    .thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/users")
                            .param("search", "ana")
                            .param("role", "BUYER")
                            .param("status", "SUSPENDED"))
                    .andExpect(status().isOk());

            verify(userService).listUsers("ana", Role.BUYER, UserStatus.SUSPENDED, 0, 20);
        }

        @Test
        @DisplayName("400 – unknown role")
        @WithMockUser(roles = ADMIN)
        void listUsers_unknownRole() throws Exception {
            mockMvc.perform(get("/admin/users").param("role", "WHATEVER"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("400 – page is not numeric")
        @WithMockUser(roles = ADMIN)
        void listUsers_invalidPageType() throws Exception {
            mockMvc.perform(get("/admin/users").param("page", "abc"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'page'"));

            verifyNoInteractions(userService);
        }
    }

    // -------------------------------------------------------------------------
    // Banners
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("GET /admin/banners")
    class GetAllBanners {

        @Test
        @DisplayName("200 – returns the list of banners with their items")
        @WithMockUser(roles = ADMIN)
        void getAllBanners_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            when(bannerService.getAllBanners()).thenReturn(List.of(
                    new BannerResponse(bannerId, true, Instant.parse("2026-01-15T10:30:00Z"),
                            List.of(itemResponse(itemId, "Featured artwork")))));

            mockMvc.perform(get("/admin/banners"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Banners retrieved"))
                    .andExpect(jsonPath("$.data[0].id").value(bannerId.toString()))
                    .andExpect(jsonPath("$.data[0].items[0].id").value(itemId.toString()))
                    .andExpect(jsonPath("$.data[0].items[0].title").value("Featured artwork"));
        }
    }

    @Nested
    @DisplayName("POST /admin/banners/uploads")
    class UploadBannerImage {

        @Test
        @DisplayName("200 – uploads an image and returns the URL and publicId")
        @WithMockUser(roles = ADMIN)
        void upload_success() throws Exception {
            byte[] bytes = {1, 2, 3};
            MockMultipartFile file = new MockMultipartFile(
                    "file", "banner.png", MediaType.IMAGE_PNG_VALUE, bytes);

            when(bannerService.uploadAsset(any(), eq(BannerAssetType.IMAGE))).thenReturn(
                    new UploadedAssetResponse(
                            "https://res.cloudinary.com/example/banner.jpg",
                            "artelier/banners/banner"));

            mockMvc.perform(multipart("/admin/banners/uploads")
                            .file(file)
                            .param("assetType", "IMAGE"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Asset uploaded"))
                    .andExpect(jsonPath("$.data.url")
                            .value("https://res.cloudinary.com/example/banner.jpg"))
                    .andExpect(jsonPath("$.data.publicId").value("artelier/banners/banner"));

            verify(bannerService).uploadAsset(any(), eq(BannerAssetType.IMAGE));
        }

        @Test
        @DisplayName("400 – missing 'file' part")
        @WithMockUser(roles = ADMIN)
        void upload_missingPart() throws Exception {
            mockMvc.perform(multipart("/admin/banners/uploads")
                            .param("assetType", "IMAGE"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("400 – missing 'assetType' parameter")
        @WithMockUser(roles = ADMIN)
        void upload_missingAssetType() throws Exception {
            MockMultipartFile file = new MockMultipartFile(
                    "file", "banner.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3});

            mockMvc.perform(multipart("/admin/banners/uploads").file(file))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(bannerService);
        }
    }

    @Nested
    @DisplayName("POST /admin/banners")
    class CreateBanner {

        @Test
        @DisplayName("201 – creates a banner with one item")
        @WithMockUser(roles = ADMIN)
        void create_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            when(bannerService.createBanner(any())).thenReturn(
                    new BannerResponse(bannerId, true, Instant.now(), List.of()));

            mockMvc.perform(post("/admin/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"isActive\": true, \"items\": [" + itemJson(1) + "]}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.message").value("Banner created"))
                    .andExpect(jsonPath("$.data.id").value(bannerId.toString()));

            verify(bannerService).createBanner(argThat(r -> r.items().size() == 1));
        }

        @Test
        @DisplayName("400 – items is empty")
        @WithMockUser(roles = ADMIN)
        void create_emptyItems() throws Exception {
            mockMvc.perform(post("/admin/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"items\": []}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[0].field").value("items"));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("400 – items is missing")
        @WithMockUser(roles = ADMIN)
        void create_missingItems() throws Exception {
            mockMvc.perform(post("/admin/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"isActive\": true}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data[0].field").value("items"));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("400 – more than 20 items")
        @WithMockUser(roles = ADMIN)
        void create_tooManyItems() throws Exception {
            String items = String.join(",", Collections.nCopies(21, itemJson(1)));

            mockMvc.perform(post("/admin/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"items\": [" + items + "]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data[0].field").value("items"));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("400 – item has no background source")
        @WithMockUser(roles = ADMIN)
        void create_itemWithoutBackground() throws Exception {
            String invalidItem = """
                    { "sortOrder": 1, "showTitle": false, "showDescription": false, "showButton": false }
                    """;

            mockMvc.perform(post("/admin/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"items\": [" + invalidItem + "]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data[?(@.message=='At least one background source must be provided')]").exists());

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("400 – malformed JSON")
        @WithMockUser(roles = ADMIN)
        void create_malformedJson() throws Exception {
            mockMvc.perform(post("/admin/banners")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ esto no es json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

            verifyNoInteractions(bannerService);
        }
    }

    @Nested
    @DisplayName("PATCH /admin/banners/{bannerId}/status")
    class UpdateBannerStatus {

        @Test
        @DisplayName("204 – deactivates a banner")
        @WithMockUser(roles = ADMIN)
        void updateStatus_success() throws Exception {
            UUID bannerId = UUID.randomUUID();

            mockMvc.perform(patch("/admin/banners/{id}/status", bannerId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"isActive\": false }"))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));

            verify(bannerService).updateBannerStatus(bannerId, false);
        }

        @Test
        @DisplayName("400 – malformed body")
        @WithMockUser(roles = ADMIN)
        void updateStatus_malformedBody() throws Exception {
            mockMvc.perform(patch("/admin/banners/{id}/status", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ esto no es json"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(bannerService);
        }
    }

    @Nested
    @DisplayName("DELETE /admin/banners/{bannerId}")
    class DeleteBanner {

        @Test
        @DisplayName("204 – deletes the banner")
        @WithMockUser(roles = ADMIN)
        void deleteBanner_success() throws Exception {
            UUID bannerId = UUID.randomUUID();

            mockMvc.perform(delete("/admin/banners/{id}", bannerId))
                    .andExpect(status().isNoContent());

            verify(bannerService).deleteBanner(bannerId);
        }

        @Test
        @DisplayName("400 – malformed UUID")
        @WithMockUser(roles = ADMIN)
        void deleteBanner_invalidUuid() throws Exception {
            mockMvc.perform(delete("/admin/banners/{id}", "nope"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(bannerService);
        }
    }

    // -------------------------------------------------------------------------
    // Banner items
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /admin/banners/{bannerId}/items")
    class AddBannerItem {

        @Test
        @DisplayName("201 – adds an item at the end")
        @WithMockUser(roles = ADMIN)
        void add_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            when(bannerService.addItem(eq(bannerId), any(ItemBannerRequest.class)))
                    .thenReturn(itemResponse(itemId, "Handmade Ceramics"));

            mockMvc.perform(post("/admin/banners/{id}/items", bannerId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(itemJson(1)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.message").value("Item added"))
                    .andExpect(jsonPath("$.data.id").value(itemId.toString()))
                    .andExpect(jsonPath("$.data.title").value("Handmade Ceramics"));
        }

        @Test
        @DisplayName("400 – sortOrder is less than 1")
        @WithMockUser(roles = ADMIN)
        void add_invalidSortOrder() throws Exception {
            mockMvc.perform(post("/admin/banners/{id}/items", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(itemJson(0)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data[0].field").value("sortOrder"));

            verifyNoInteractions(bannerService);
        }

        @Test
        @DisplayName("400 – showTitle is enabled without a title")
        @WithMockUser(roles = ADMIN)
        void add_titleRequired() throws Exception {
            String json = """
                    {
                      "sortOrder": 1,
                      "showTitle": true,
                      "backgroundImageUrl": "https://res.cloudinary.com/demo/image/upload/banner.jpg",
                      "showDescription": false,
                      "showButton": false
                    }
                    """;

            mockMvc.perform(post("/admin/banners/{id}/items", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data[?(@.message=='A title is required when showTitle is enabled')]").exists());

            verifyNoInteractions(bannerService);
        }
    }

    @Nested
    @DisplayName("POST /admin/banners/{bannerId}/items/{order}")
    class InsertBannerItem {

        @Test
        @DisplayName("201 – inserts an item at the specified position")
        @WithMockUser(roles = ADMIN)
        void insert_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            when(bannerService.addItem(eq(bannerId), any(ItemBannerRequest.class), eq(2)))
                    .thenReturn(itemResponse(UUID.randomUUID(), "Handmade Ceramics"));

            mockMvc.perform(post("/admin/banners/{id}/items/{order}", bannerId, 2)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(itemJson(2)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.message").value("Item added"));

            verify(bannerService).addItem(eq(bannerId), any(ItemBannerRequest.class), eq(2));
        }

        @Test
        @DisplayName("400 – order is not numeric")
        @WithMockUser(roles = ADMIN)
        void insert_invalidOrderType() throws Exception {
            mockMvc.perform(post("/admin/banners/{id}/items/{order}", UUID.randomUUID(), "abc")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(itemJson(1)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'order'"));

            verifyNoInteractions(bannerService);
        }
    }

    @Nested
    @DisplayName("PUT /admin/banners/{bannerId}/items/{itemId}")
    class UpdateBannerItem {

        @Test
        @DisplayName("200 – updates the item")
        @WithMockUser(roles = ADMIN)
        void update_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            when(bannerService.updateItem(eq(bannerId), eq(itemId), any()))
                    .thenReturn(itemResponse(itemId, "Updated artwork"));

            mockMvc.perform(put("/admin/banners/{b}/items/{i}", bannerId, itemId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(ITEM_UPDATE_JSON))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Item updated"))
                    .andExpect(jsonPath("$.data.title").value("Updated artwork"));
        }

        @Test
        @DisplayName("400 – showButton is enabled without a label or URL")
        @WithMockUser(roles = ADMIN)
        void update_buttonRequired() throws Exception {
            String json = """
                    {
                      "title": "x",
                      "showTitle": true,
                      "backgroundImageUrl": "https://res.cloudinary.com/demo/image/upload/banner.jpg",
                      "showDescription": false,
                      "showButton": true
                    }
                    """;

            mockMvc.perform(put("/admin/banners/{b}/items/{i}", UUID.randomUUID(), UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data[?(@.message=='Button label and URL are required when showButton is enabled')]").exists());

            verifyNoInteractions(bannerService);
        }
    }

    @Nested
    @DisplayName("PATCH /admin/banners/{bannerId}/items/{itemId}/status")
    class UpdateBannerItemStatus {

        @Test
        @DisplayName("204 – activates an item")
        @WithMockUser(roles = ADMIN)
        void itemStatus_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            mockMvc.perform(patch("/admin/banners/{b}/items/{i}/status", bannerId, itemId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"isActive\": true }"))
                    .andExpect(status().isNoContent());

            verify(bannerService).updateItemStatus(bannerId, itemId, true);
        }
    }

    @Nested
    @DisplayName("PATCH /admin/banners/{bannerId}/items/{itemId}/position")
    class MoveBannerItem {

        @Test
        @DisplayName("204 – moves the item to position 2")
        @WithMockUser(roles = ADMIN)
        void move_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            mockMvc.perform(patch("/admin/banners/{b}/items/{i}/position", bannerId, itemId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"newOrder\": 2 }"))
                    .andExpect(status().isNoContent());

            verify(bannerService).moveItem(bannerId, itemId, 2);
        }
    }

    @Nested
    @DisplayName("DELETE /admin/banners/{bannerId}/items/{itemId}")
    class DeleteBannerItem {

        @Test
        @DisplayName("204 – deletes the item")
        @WithMockUser(roles = ADMIN)
        void deleteItem_success() throws Exception {
            UUID bannerId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            mockMvc.perform(delete("/admin/banners/{b}/items/{i}", bannerId, itemId))
                    .andExpect(status().isNoContent());

            verify(bannerService).deleteItem(bannerId, itemId);
        }
    }

    // -------------------------------------------------------------------------
    // Products
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("DELETE /admin/products/{productId}/images/{imageId}")
    class DeleteProductImage {

        @Test
        @DisplayName("200 – deletes a product image and returns updated product")
        @WithMockUser(roles = ADMIN)
        void deleteImage_success() throws Exception {
            UUID productId = UUID.randomUUID();
            UUID imageId = UUID.randomUUID();
            when(productService.deleteProductImage(productId, imageId))
                    .thenReturn(productResponse(productId, true));

            mockMvc.perform(delete("/admin/products/{productId}/images/{imageId}", productId, imageId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(productId.toString()));

            verify(productService).deleteProductImage(productId, imageId);
        }

        @Test
        @DisplayName("400 – malformed productId UUID")
        @WithMockUser(roles = ADMIN)
        void deleteImage_invalidProductId() throws Exception {
            mockMvc.perform(delete("/admin/products/{productId}/images/{imageId}", "not-a-uuid", UUID.randomUUID()))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(productService);
        }
    }

    // -------------------------------------------------------------------------
    // Categories
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("GET /admin/categories")
    class ListCategories {

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - passes the search and a default page size of 20")
        void lists() throws Exception {
            when(categoryService.search(eq("cera"), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/categories").param("search", "cera"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content").isEmpty());

            verify(categoryService).search(eq("cera"),
                    argThat((Pageable page) -> page.getPageSize() == 20));
        }
    }

    @Nested
    @DisplayName("POST /admin/categories")
    class CreateCategory {

        @Test
        @DisplayName("201 – name alone is enough, no slug needed")
        @WithMockUser(roles = ADMIN)
        void create_nameOnly() throws Exception {
            when(categoryService.create(any())).thenReturn(
                    new CategoryResponse(UUID.randomUUID(), "Ceramics", "ceramics", null));

            mockMvc.perform(post("/admin/categories")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\": \"Ceramics\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.slug").value("ceramics"));
        }

        @Test
        @DisplayName("201 – creates a category")
        @WithMockUser(roles = ADMIN)
        void create_success() throws Exception {
            UUID id = UUID.randomUUID();
            when(categoryService.create(any())).thenReturn(
                    new CategoryResponse(id, "Ceramics", "ceramics", "Handmade ceramic products"));

            mockMvc.perform(post("/admin/categories")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    { "name": "Ceramics", "slug": "ceramics", "description": "Handmade ceramic products" }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.message").value("Category created"))
                    .andExpect(jsonPath("$.data.id").value(id.toString()))
                    .andExpect(jsonPath("$.data.slug").value("ceramics"));

            verify(categoryService).create(argThat(r ->
                    r.name().equals("Ceramics") && "Handmade ceramic products".equals(r.description())));
        }
    }

    // -------------------------------------------------------------------------
    // Test fixtures & helpers
    // -------------------------------------------------------------------------

    private static String itemJson(int sortOrder) {
        return """
                {
                  "sortOrder": %d,
                  "title": "Handmade Ceramics",
                  "showTitle": true,
                  "backgroundImageUrl": "https://res.cloudinary.com/demo/image/upload/banner.jpg",
                  "backgroundImageCloudinaryId": "artelier/banners/banner",
                  "model3dUrl": null,
                  "model3dPublicId": null,
                  "description": null,
                  "showDescription": false,
                  "buttonLabel": null,
                  "buttonUrl": null,
                  "showButton": false
                }
                """.formatted(sortOrder);
    }

    private static String productJson(UUID categoryId) {
        return """
                {
                  "categoryId": "%s",
                  "name": "Handmade Ceramic Mug",
                  "description": "Beautiful handmade mug",
                  "story": null,
                  "price": 49.99,
                  "stockType": "AVAILABLE",
                  "stockQuantity": 10,
                  "isCustomOrder": false,
                  "isActive": true
                }
                """.formatted(categoryId);
    }

    private static MockMultipartFile dataPart(String json) {
        return new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes());
    }

    private static MockMultipartFile imagePart() {
        return new MockMultipartFile("images", "mug.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3});
    }

    private static ItemBannerResponse itemResponse(UUID id, String title) {
        return new ItemBannerResponse(id, true, 1, title, true,
                "https://res.cloudinary.com/demo/image/upload/banner.jpg", "artelier/banners/banner",
                null, null, null, false, null, null, false);
    }

    private static ProductResponse productResponse(UUID id, boolean active) {
        return new ProductResponse(id,
                new CategoryResponse(UUID.randomUUID(), "Ceramics", "ceramics", null),
                "Handmade Ceramic Mug", "handmade-ceramic-mug", null, null,
                new BigDecimal("49.99"), StockType.AVAILABLE, 10, false, active,
                Instant.parse("2026-01-15T10:30:00Z"), List.of());
    }

    // -------------------------------------------------------------------------
    // Custom orders
    // -------------------------------------------------------------------------

    private static CustomOrderResponse customOrder(UUID id, CustomOrderStatus orderStatus) {
        return new CustomOrderResponse(id, "A walnut bowl", orderStatus, Instant.now(), Instant.now(),
                List.of(), new CustomOrderResponse.Customer(
                        UUID.randomUUID(), "Ana", "Perez", "ana@example.com", null, null));
    }

    @Nested
    @DisplayName("GET /admin/products")
    class ListProducts {

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - passes search, filters and pagination to the service")
        void passesFilters() throws Exception {
            UUID categoryId = UUID.randomUUID();
            when(productService.listForAdmin(eq("taza"), eq(categoryId), eq(false), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/products")
                            .param("search", "taza")
                            .param("categoryId", categoryId.toString())
                            .param("active", "false")
                            .param("page", "2")
                            .param("size", "5"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content").isEmpty());

            verify(productService).listForAdmin(eq("taza"), eq(categoryId), eq(false),
                    argThat((Pageable page) -> page.getPageNumber() == 2 && page.getPageSize() == 5));
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - without parameters applies no filters and a page size of 20")
        void usesDefaults() throws Exception {
            when(productService.listForAdmin(any(), any(), any(), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/products"))
                    .andExpect(status().isOk());

            verify(productService).listForAdmin(isNull(), isNull(), isNull(),
                    argThat((Pageable page) -> page.getPageSize() == 20));
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"categoryId, not-a-uuid", "active, maybe"})
        @WithMockUser(roles = ADMIN)
        @DisplayName("400 - malformed filter")
        void rejectsMalformedFilter(String name, String value) throws Exception {
            mockMvc.perform(get("/admin/products").param(name, value))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(productService);
        }
    }

    @Nested
    @DisplayName("/admin/custom-orders")
    class CustomOrders {

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - passes search, status and default page size to the service")
        void lists() throws Exception {
            UUID id = UUID.randomUUID();
            when(customOrderService.list(eq("ana"), eq(CustomOrderStatus.NEW), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(customOrder(id, CustomOrderStatus.NEW))));

            mockMvc.perform(get("/admin/custom-orders").param("search", "ana").param("status", "NEW"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[0].id").value(id.toString()))
                    .andExpect(jsonPath("$.data.content[0].customer.email").value("ana@example.com"));

            verify(customOrderService).list(eq("ana"), eq(CustomOrderStatus.NEW),
                    argThat((Pageable page) -> page.getPageSize() == 20));
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("400 - unknown status filter")
        void rejectsUnknownStatusFilter() throws Exception {
            mockMvc.perform(get("/admin/custom-orders").param("status", "WHATEVER"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(customOrderService);
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - returns the detail")
        void returnsDetail() throws Exception {
            UUID id = UUID.randomUUID();
            when(customOrderService.getById(id)).thenReturn(customOrder(id, CustomOrderStatus.NEW));

            mockMvc.perform(get("/admin/custom-orders/{id}", id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.description").value("A walnut bowl"));
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("404 - unknown id")
        void detailNotFound() throws Exception {
            UUID id = UUID.randomUUID();
            when(customOrderService.getById(id))
                    .thenThrow(ArtelierException.notFound("Custom order not found"));

            mockMvc.perform(get("/admin/custom-orders/{id}", id))
                    .andExpect(status().isNotFound());
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - changes the status")
        void changesStatus() throws Exception {
            UUID id = UUID.randomUUID();
            when(customOrderService.updateStatus(id, CustomOrderStatus.ACCEPTED))
                    .thenReturn(customOrder(id, CustomOrderStatus.ACCEPTED));

            mockMvc.perform(patch("/admin/custom-orders/{id}/status", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"ACCEPTED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("ACCEPTED"));
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("400 - status is required")
        void requiresStatus() throws Exception {
            mockMvc.perform(patch("/admin/custom-orders/{id}/status", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(customOrderService);
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("409 - invalid transition")
        void rejectsInvalidTransition() throws Exception {
            UUID id = UUID.randomUUID();
            when(customOrderService.updateStatus(id, CustomOrderStatus.NEW))
                    .thenThrow(ArtelierException.conflict("Invalid transition"));

            mockMvc.perform(patch("/admin/custom-orders/{id}/status", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"NEW\"}"))
                    .andExpect(status().isConflict());
        }
    }

    @Nested
    @DisplayName("/admin/orders")
    class Orders {

        private AdminOrderResponse order(UUID id) {
            return new AdminOrderResponse(id, OrderStatus.SHIPPED, "Ana Pérez", "ana@example.com", null,
                    BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN, "Calle 1", null, "GU-1",
                    Instant.now(), List.of());
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - passes every filter to the service")
        void passesFilters() throws Exception {
            LocalDate from = LocalDate.of(2026, 12, 1);
            LocalDate to = LocalDate.of(2026, 12, 31);
            when(orderService.listForAdmin(eq("ana"), eq(OrderStatus.PAID), eq(from), eq(to), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/admin/orders")
                            .param("search", "ana")
                            .param("status", "PAID")
                            .param("from", "2026-12-01")
                            .param("to", "2026-12-31"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content").isEmpty());
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("400 - malformed date")
        void rejectsMalformedDate() throws Exception {
            mockMvc.perform(get("/admin/orders").param("from", "ayer"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(orderService);
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - detail")
        void detail() throws Exception {
            UUID id = UUID.randomUUID();
            when(orderService.getForAdmin(id)).thenReturn(order(id));

            mockMvc.perform(get("/admin/orders/{id}", id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.customerName").value("Ana Pérez"));
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("200 - ships with a guide")
        void ships() throws Exception {
            UUID id = UUID.randomUUID();
            when(orderService.ship(id, "GU-1")).thenReturn(order(id));

            mockMvc.perform(patch("/admin/orders/{id}/ship", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"trackingGuide\": \"GU-1\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.trackingGuide").value("GU-1"));
        }

        @Test
        @WithMockUser(roles = ADMIN)
        @DisplayName("400 - blank guide")
        void rejectsBlankGuide() throws Exception {
            mockMvc.perform(patch("/admin/orders/{id}/ship", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"trackingGuide\": \" \"}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(orderService);
        }
    }
}
