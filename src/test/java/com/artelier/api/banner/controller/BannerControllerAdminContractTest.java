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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * HTTP contract of the admin endpoints of {@code /banners}: status codes, response envelope,
 * delegation to the service (exact arguments) and translation of service errors.
 *
 * <p>Filters are disabled and the caller is a mock ADMIN so this class only checks behavior;
 * who may call what lives in {@link BannerControllerSecurityTest} and payload validation in
 * {@link BannerControllerValidationTest}.</p>
 */
@WebMvcTest(BannerController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(JacksonTestConfig.class)
@WithSecurity
@WithMockUser(roles = "ADMIN")
@DisplayName("BannerController - admin endpoints contract")
class BannerControllerAdminContractTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    private static final UUID BANNER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID ITEM_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final Instant CREATED_AT = Instant.parse("2026-10-27T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BannerService bannerService;

    private static ItemBannerResponse itemResponse(UUID id, int order, String title) {
        return new ItemBannerResponse(
                id, true, order, title, true,
                BannerTestJson.IMAGE_URL, "artelier/banners/bg",
                null, null,
                "Handmade pieces", true,
                "Shop now", "https://artelier.com/shop", true);
    }

    private static BannerResponse bannerResponse(UUID id, boolean active, ItemBannerResponse... items) {
        return new BannerResponse(id, active, CREATED_AT, List.of(items));
    }

    private static String bannerBody(Boolean isActive, int items) {
        return BannerTestJson.write(BannerTestJson.banner(isActive, items));
    }

    private static String itemBody() {
        return BannerTestJson.write(BannerTestJson.item());
    }

    private static String itemUpdateBody() {
        return BannerTestJson.write(BannerTestJson.itemUpdate());
    }

    @Test
    @DisplayName("GET /banners/admin - 200, returns every banner in the order given by the service")
    void getAllBanners() throws Exception {
        UUID second = UUID.randomUUID();
        when(bannerService.getAllBanners()).thenReturn(List.of(
                bannerResponse(BANNER_ID, false, itemResponse(ITEM_ID, 1, "A")),
                bannerResponse(second, true, itemResponse(UUID.randomUUID(), 1, "B"))));

        mockMvc.perform(get("/banners/admin"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Banners retrieved"))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(BANNER_ID.toString()))
                .andExpect(jsonPath("$.data[0].isActive").value(false))
                .andExpect(jsonPath("$.data[0].items[0].title").value("A"))
                .andExpect(jsonPath("$.data[1].id").value(second.toString()));

        verify(bannerService, times(1)).getAllBanners();
        verify(bannerService, never()).getActiveBanners();
    }

    @Test
    @DisplayName("GET /banners/admin - 200 with an empty list inside the standard envelope")
    void getAllBannersEmpty() throws Exception {
        when(bannerService.getAllBanners()).thenReturn(List.of());

        mockMvc.perform(get("/banners/admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("GET /banners/admin - 500 with the generic body when the service fails unexpectedly")
    void getAllBannersUnexpectedFailure() throws Exception {
        when(bannerService.getAllBanners()).thenThrow(new IllegalStateException("db down"));

        mockMvc.perform(get("/banners/admin"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Something went wrong"));
    }

    @Test
    @DisplayName("GET /banners/admin - an ArtelierException keeps its own status and message (cause not leaked)")
    void getAllBannersArtelierException() throws Exception {
        when(bannerService.getAllBanners()).thenThrow(
                new ArtelierException("Banners unavailable", HttpStatus.SERVICE_UNAVAILABLE,
                        new IllegalStateException("internal detail")));

        mockMvc.perform(get("/banners/admin"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Banners unavailable"));
    }

    @Test
    @DisplayName("POST /banners - 201 with the created banner and the request mapped to the service")
    void createBanner() throws Exception {
        when(bannerService.createBanner(any(BannerRequest.class)))
                .thenReturn(bannerResponse(BANNER_ID, true, itemResponse(ITEM_ID, 1, "Summer")));

        mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON).content(bannerBody(null, 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Banner created"))
                .andExpect(jsonPath("$.data.id").value(BANNER_ID.toString()))
                .andExpect(jsonPath("$.data.items[0].id").value(ITEM_ID.toString()));

        ArgumentCaptor<BannerRequest> captor = ArgumentCaptor.forClass(BannerRequest.class);
        verify(bannerService).createBanner(captor.capture());
        BannerRequest sent = captor.getValue();
        assertNull(sent.isActive(), "an omitted isActive must reach the service as null");
        assertEquals(2, sent.items().size());
        ItemBannerRequest first = sent.items().getFirst();
        assertEquals(1, first.sortOrder());
        assertEquals("Summer", first.title());
        assertTrue(first.showTitle());
        assertEquals(BannerTestJson.IMAGE_URL, first.backgroundImageUrl());
        assertEquals("artelier/banners/bg", first.backgroundImageCloudinaryId());
        assertEquals("Handmade pieces", first.description());
        assertEquals("Shop now", first.buttonLabel());
        assertEquals("https://artelier.com/shop", first.buttonUrl());
        assertTrue(first.showButton());
    }

    @Test
    @DisplayName("POST /banners - isActive=false is forwarded as false")
    void createBannerForwardsIsActiveFalse() throws Exception {
        when(bannerService.createBanner(any(BannerRequest.class)))
                .thenReturn(bannerResponse(BANNER_ID, false, itemResponse(ITEM_ID, 1, "Summer")));

        mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON).content(bannerBody(false, 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isActive").value(false));

        ArgumentCaptor<BannerRequest> captor = ArgumentCaptor.forClass(BannerRequest.class);
        verify(bannerService).createBanner(captor.capture());
        assertEquals(Boolean.FALSE, captor.getValue().isActive());
    }

    @Test
    @DisplayName("POST /banners - 415 when the body is not JSON")
    void createBannerUnsupportedMediaType() throws Exception {
        mockMvc.perform(post("/banners").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Unsupported media type"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners - 400 when the JSON is malformed")
    void createBannerMalformedJson() throws Exception {
        mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON).content("{\"items\": ["))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners - 400 when the body is missing")
    void createBannerMissingBody() throws Exception {
        mockMvc.perform(post("/banners").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/status - 204 without body and delegates the flag")
    void updateBannerStatus() throws Exception {
        mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "false"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(bannerService).updateBannerStatus(BANNER_ID, false);
        verifyNoMoreInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/status - isActive=true is delegated as true")
    void updateBannerStatusTrue() throws Exception {
        mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "true"))
                .andExpect(status().isNoContent());

        verify(bannerService).updateBannerStatus(BANNER_ID, true);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/status - 400 when isActive is missing")
    void updateBannerStatusMissingParam() throws Exception {
        mockMvc.perform(patch("/banners/{id}/status", BANNER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Missing required parameter 'isActive'"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/status - 400 when isActive is not a boolean")
    void updateBannerStatusInvalidBoolean() throws Exception {
        mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "maybe"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'isActive'"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/status - 400 when the banner id is not a UUID")
    void updateBannerStatusInvalidUuid() throws Exception {
        mockMvc.perform(patch("/banners/{id}/status", "not-a-uuid").param("isActive", "true"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/status - 404 when the banner does not exist")
    void updateBannerStatusNotFound() throws Exception {
        doThrow(BannerNotFoundException.byId(BANNER_ID)).when(bannerService).updateBannerStatus(BANNER_ID, true);

        mockMvc.perform(patch("/banners/{id}/status", BANNER_ID).param("isActive", "true"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Banner not found: " + BANNER_ID));
    }

    @Test
    @DisplayName("PUT /banners/{id}/status - 405, only PATCH is supported")
    void updateBannerStatusWrongMethod() throws Exception {
        mockMvc.perform(put("/banners/{id}/status", BANNER_ID).param("isActive", "true"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").value("Method not allowed"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("DELETE /banners/{id} - 204 without body")
    void deleteBanner() throws Exception {
        mockMvc.perform(delete("/banners/{id}", BANNER_ID))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(bannerService).deleteBanner(BANNER_ID);
        verifyNoMoreInteractions(bannerService);
    }

    @Test
    @DisplayName("DELETE /banners/{id} - 404 when the banner does not exist")
    void deleteBannerNotFound() throws Exception {
        doThrow(BannerNotFoundException.byId(BANNER_ID)).when(bannerService).deleteBanner(BANNER_ID);

        mockMvc.perform(delete("/banners/{id}", BANNER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Banner not found: " + BANNER_ID));
    }

    @Test
    @DisplayName("DELETE /banners/{id} - 400 when the id is not a UUID")
    void deleteBannerInvalidUuid() throws Exception {
        mockMvc.perform(delete("/banners/{id}", "123"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/{id}/items - 201, appends through the 2-argument service method")
    void addItem() throws Exception {
        when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class)))
                .thenReturn(itemResponse(ITEM_ID, 3, "Summer"));

        mockMvc.perform(post("/banners/{id}/items", BANNER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Item created"))
                .andExpect(jsonPath("$.data.id").value(ITEM_ID.toString()))
                .andExpect(jsonPath("$.data.sortOrder").value(3));

        ArgumentCaptor<ItemBannerRequest> captor = ArgumentCaptor.forClass(ItemBannerRequest.class);
        verify(bannerService).addItem(eq(BANNER_ID), captor.capture());
        assertEquals("Summer", captor.getValue().title());
        verify(bannerService, never()).addItem(any(UUID.class), any(ItemBannerRequest.class), anyInt());
    }

    @Test
    @DisplayName("POST /banners/{id}/items - 404 when the banner does not exist")
    void addItemBannerNotFound() throws Exception {
        when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class)))
                .thenThrow(BannerNotFoundException.byId(BANNER_ID));

        mockMvc.perform(post("/banners/{id}/items", BANNER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Banner not found: " + BANNER_ID));
    }

    @Test
    @DisplayName("POST /banners/{id}/items/position - 201, inserts through the 3-argument service method")
    void addItemAtPosition() throws Exception {
        when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class), eq(2)))
                .thenReturn(itemResponse(ITEM_ID, 2, "Summer"));

        mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID).param("order", "2")
                        .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Item created"))
                .andExpect(jsonPath("$.data.id").value(ITEM_ID.toString()))
                .andExpect(jsonPath("$.data.sortOrder").value(2));

        verify(bannerService).addItem(eq(BANNER_ID), any(ItemBannerRequest.class), eq(2));
        verify(bannerService, never()).addItem(eq(BANNER_ID), any(ItemBannerRequest.class));
    }

    @Test
    @DisplayName("POST /banners/{id}/items/position - 400 when order is missing")
    void addItemAtPositionMissingOrder() throws Exception {
        mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required parameter 'order'"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/{id}/items/position - 400 when order is not an integer")
    void addItemAtPositionNonNumericOrder() throws Exception {
        mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID).param("order", "abc")
                        .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'order'"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/{id}/items/position - 400 with the range message when the service rejects the order")
    void addItemAtPositionOutOfRange() throws Exception {
        when(bannerService.addItem(eq(BANNER_ID), any(ItemBannerRequest.class), eq(9)))
                .thenThrow(BannerItemOrderOutOfRangeException.of(9, 3));

        mockMvc.perform(post("/banners/{id}/items/position", BANNER_ID).param("order", "9")
                        .contentType(MediaType.APPLICATION_JSON).content(itemBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Order must be between 1 and 3 (requested: 9)"));
    }

    @Test
    @DisplayName("PUT /banners/{id}/items/{itemId} - 200 with the updated item and every field mapped")
    void updateItem() throws Exception {
        when(bannerService.updateItem(eq(BANNER_ID), eq(ITEM_ID), any(ItemBannerUpdateRequest.class)))
                .thenReturn(itemResponse(ITEM_ID, 2, "Summer"));

        mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Item updated"))
                .andExpect(jsonPath("$.data.id").value(ITEM_ID.toString()));

        ArgumentCaptor<ItemBannerUpdateRequest> captor = ArgumentCaptor.forClass(ItemBannerUpdateRequest.class);
        verify(bannerService).updateItem(eq(BANNER_ID), eq(ITEM_ID), captor.capture());
        ItemBannerUpdateRequest sent = captor.getValue();
        assertEquals("Summer", sent.title());
        assertTrue(sent.showTitle());
        assertEquals(BannerTestJson.IMAGE_URL, sent.backgroundImageUrl());
        assertEquals("artelier/banners/bg", sent.backgroundImageCloudinaryId());
        assertNull(sent.model3dUrl());
        assertNull(sent.model3dPublicId());
        assertEquals("Handmade pieces", sent.description());
        assertTrue(sent.showDescription());
        assertEquals("Shop now", sent.buttonLabel());
        assertEquals("https://artelier.com/shop", sent.buttonUrl());
        assertTrue(sent.showButton());
    }

    @Test
    @DisplayName("PUT /banners/{id}/items/{itemId} - 404 when the banner does not exist")
    void updateItemBannerNotFound() throws Exception {
        when(bannerService.updateItem(eq(BANNER_ID), eq(ITEM_ID), any(ItemBannerUpdateRequest.class)))
                .thenThrow(BannerNotFoundException.byId(BANNER_ID));

        mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Banner not found: " + BANNER_ID));
    }

    @Test
    @DisplayName("PUT /banners/{id}/items/{itemId} - 404 naming both ids when the item is not in the banner")
    void updateItemItemNotFound() throws Exception {
        when(bannerService.updateItem(eq(BANNER_ID), eq(ITEM_ID), any(ItemBannerUpdateRequest.class)))
                .thenThrow(BannerItemNotFoundException.of(BANNER_ID, ITEM_ID));

        mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Banner item not found: " + ITEM_ID + " in banner " + BANNER_ID));
    }

    @Test
    @DisplayName("PUT /banners/{id}/items/{itemId} - 400 when the item id is not a UUID")
    void updateItemInvalidItemId() throws Exception {
        mockMvc.perform(put("/banners/{id}/items/{itemId}", BANNER_ID, "nope")
                        .contentType(MediaType.APPLICATION_JSON).content(itemUpdateBody()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/status - 204 and delegates the flag")
    void updateItemStatus() throws Exception {
        mockMvc.perform(patch("/banners/{id}/items/{itemId}/status", BANNER_ID, ITEM_ID).param("isActive", "false"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(bannerService).updateItemStatus(BANNER_ID, ITEM_ID, false);
        verifyNoMoreInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/status - 400 when isActive is missing")
    void updateItemStatusMissingParam() throws Exception {
        mockMvc.perform(patch("/banners/{id}/items/{itemId}/status", BANNER_ID, ITEM_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required parameter 'isActive'"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/status - 404 when the item is not in the banner")
    void updateItemStatusItemNotFound() throws Exception {
        doThrow(BannerItemNotFoundException.of(BANNER_ID, ITEM_ID))
                .when(bannerService).updateItemStatus(BANNER_ID, ITEM_ID, true);

        mockMvc.perform(patch("/banners/{id}/items/{itemId}/status", BANNER_ID, ITEM_ID).param("isActive", "true"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/position - 204 and delegates the new order")
    void moveItem() throws Exception {
        mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":2}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(bannerService).moveItem(BANNER_ID, ITEM_ID, 2);
        verifyNoMoreInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/position - 400 'Validation failed' when newOrder is null, 0, negative or absent")
    void moveItemInvalidBody() throws Exception {
        for (String body : new String[]{"{\"newOrder\":null}", "{\"newOrder\":0}", "{\"newOrder\":-3}", "{}"}) {
            mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"));
        }

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/position - 400 when newOrder is not a number")
    void moveItemNonNumericOrder() throws Exception {
        mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":\"first\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/position - 400 with the range message when out of range")
    void moveItemOutOfRange() throws Exception {
        doThrow(BannerItemOrderOutOfRangeException.of(7, 3)).when(bannerService).moveItem(BANNER_ID, ITEM_ID, 7);

        mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":7}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Order must be between 1 and 3 (requested: 7)"));
    }

    @Test
    @DisplayName("PATCH /banners/{id}/items/{itemId}/position - 404 when the item is not in the banner")
    void moveItemNotFound() throws Exception {
        doThrow(BannerItemNotFoundException.of(BANNER_ID, ITEM_ID)).when(bannerService).moveItem(BANNER_ID, ITEM_ID, 1);

        mockMvc.perform(patch("/banners/{id}/items/{itemId}/position", BANNER_ID, ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newOrder\":1}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DELETE /banners/{id}/items/{itemId} - 204 without body")
    void deleteItem() throws Exception {
        mockMvc.perform(delete("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(bannerService).deleteItem(BANNER_ID, ITEM_ID);
        verifyNoMoreInteractions(bannerService);
    }

    @Test
    @DisplayName("DELETE /banners/{id}/items/{itemId} - 404 when the item is not in the banner")
    void deleteItemNotFound() throws Exception {
        doThrow(BannerItemNotFoundException.of(BANNER_ID, ITEM_ID)).when(bannerService).deleteItem(BANNER_ID, ITEM_ID);

        mockMvc.perform(delete("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Banner item not found: " + ITEM_ID + " in banner " + BANNER_ID));
    }

    @Test
    @DisplayName("DELETE /banners/{id}/items/{itemId} - 400 passes through when the service refuses to remove the last item")
    void deleteLastItemRefused() throws Exception {
        doThrow(ArtelierException.badRequest("A banner must keep at least one item"))
                .when(bannerService).deleteItem(BANNER_ID, ITEM_ID);

        mockMvc.perform(delete("/banners/{id}/items/{itemId}", BANNER_ID, ITEM_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("A banner must keep at least one item"));
    }

    @Test
    @DisplayName("GET on an unknown banner route - 404 with the standard body")
    void unknownRoute() throws Exception {
        mockMvc.perform(get("/banners/admin/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Resource not found"));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/upload - 200 with an image asset")
    void uploadImage() throws Exception {
        byte[] bytes = {1, 2, 3, 4};

        MockMultipartFile file = new MockMultipartFile(
                "file", "banner.png", MediaType.IMAGE_PNG_VALUE, bytes);

        when(bannerService.uploadAsset(any(MultipartFile.class), eq(BannerAssetType.IMAGE)))
                .thenReturn(new UploadedAssetResponse(
                        "https://res.cloudinary.com/artelier/image/upload/x.png",
                        "artelier/banners/x"));

        mockMvc.perform(multipart("/banners/upload")
                        .file(file)
                        .param("assetType", "IMAGE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Asset uploaded"))
                .andExpect(jsonPath("$.data.url")
                        .value("https://res.cloudinary.com/artelier/image/upload/x.png"))
                .andExpect(jsonPath("$.data.publicId").value("artelier/banners/x"));

        ArgumentCaptor<MultipartFile> captor = ArgumentCaptor.forClass(MultipartFile.class);
        verify(bannerService).uploadAsset(captor.capture(), eq(BannerAssetType.IMAGE));

        assertEquals("banner.png", captor.getValue().getOriginalFilename());
        assertArrayEquals(bytes, captor.getValue().getBytes());
    }

    @Test
    @DisplayName("POST /banners/upload - 200 with a GLB model asset")
    void uploadModel3d() throws Exception {
        byte[] bytes = {1, 2, 3, 4};

        MockMultipartFile file = new MockMultipartFile(
                "file", "banner.glb", MediaType.APPLICATION_OCTET_STREAM_VALUE, bytes);

        when(bannerService.uploadAsset(any(MultipartFile.class), eq(BannerAssetType.MODEL_3D)))
                .thenReturn(new UploadedAssetResponse(
                        "https://res.cloudinary.com/artelier/raw/upload/x.glb",
                        "artelier/banners/x"));

        mockMvc.perform(multipart("/banners/upload")
                        .file(file)
                        .param("assetType", "MODEL_3D"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Asset uploaded"))
                .andExpect(jsonPath("$.data.url")
                        .value("https://res.cloudinary.com/artelier/raw/upload/x.glb"))
                .andExpect(jsonPath("$.data.publicId").value("artelier/banners/x"));

        ArgumentCaptor<MultipartFile> captor = ArgumentCaptor.forClass(MultipartFile.class);
        verify(bannerService).uploadAsset(captor.capture(), eq(BannerAssetType.MODEL_3D));

        assertEquals("banner.glb", captor.getValue().getOriginalFilename());
        assertArrayEquals(bytes, captor.getValue().getBytes());
    }

    @Test
    @DisplayName("POST /banners/upload - 400 when the 'file' part is missing")
    void uploadMissingFilePart() throws Exception {
        mockMvc.perform(multipart("/banners/upload")
                        .param("assetType", "IMAGE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/upload - 400 when the 'assetType' parameter is missing")
    void uploadMissingAssetTypePart() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "banner.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3});

        mockMvc.perform(multipart("/banners/upload")
                        .file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(bannerService);
    }

    @Test
    @DisplayName("POST /banners/upload - 400 when the service rejects the asset")
    void uploadAssetRejectedByService() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "banner.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3});

        when(bannerService.uploadAsset(any(MultipartFile.class), eq(BannerAssetType.IMAGE)))
                .thenThrow(ArtelierException.badRequest("File is not a supported image"));

        mockMvc.perform(multipart("/banners/upload")
                        .file(file)
                        .param("assetType", "IMAGE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("File is not a supported image"));

        verify(bannerService).uploadAsset(any(MultipartFile.class), eq(BannerAssetType.IMAGE));
    }

    @Test
    @DisplayName("POST /banners/upload - 415 when the request is not multipart")
    void uploadNotMultipart() throws Exception {
        mockMvc.perform(post("/banners/upload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Unsupported media type"));

        verifyNoInteractions(bannerService);
    }
}