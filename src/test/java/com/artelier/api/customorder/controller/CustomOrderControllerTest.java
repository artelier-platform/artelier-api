package com.artelier.api.customorder.controller;

import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.config.TestAuth;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.customorder.dto.request.CustomOrderRequest;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.service.CustomOrderService;
import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CustomOrderController.class)
@WithSecurity
@DisplayName("CustomOrderController")
class CustomOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomOrderService customOrderService;

    @MockitoBean
    private SessionCacheService sessionCacheService;

    private static MockMultipartFile dataPart(String json) {
        return new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes());
    }

    private static MockMultipartFile imagePart() {
        return new MockMultipartFile("images", "ref.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3});
    }

    private static CustomOrderResponse response() {
        return new CustomOrderResponse(UUID.randomUUID(), "A walnut bowl", CustomOrderStatus.NEW,
                Instant.now(), Instant.now(), List.of(), new CustomOrderResponse.Customer(
                UUID.randomUUID(), "Ana", "Perez", "ana@example.com", null, null));
    }

    @Test
    @DisplayName("201 - creates the order for the authenticated user")
    void createsWithImages() throws Exception {
        UUID userId = UUID.randomUUID();
        when(customOrderService.create(eq(userId), any(CustomOrderRequest.class), anyList()))
                .thenReturn(response());

        mockMvc.perform(multipart("/custom-orders")
                        .file(dataPart("{\"description\": \"A walnut bowl\"}"))
                        .file(imagePart())
                        .with(TestAuth.buyer(userId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("NEW"));

        verify(customOrderService).create(eq(userId), eq(new CustomOrderRequest("A walnut bowl")), anyList());
    }

    @Test
    @DisplayName("201 - images are optional")
    void createsWithoutImages() throws Exception {
        UUID userId = UUID.randomUUID();
        when(customOrderService.create(eq(userId), any(CustomOrderRequest.class), isNull()))
                .thenReturn(response());

        mockMvc.perform(multipart("/custom-orders")
                        .file(dataPart("{\"description\": \"A walnut bowl\"}"))
                        .with(TestAuth.buyer(userId)))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"description\": \"   \"}"})
    @DisplayName("400 - description is required")
    void requiresDescription(String json) throws Exception {
        mockMvc.perform(multipart("/custom-orders")
                        .file(dataPart(json))
                        .with(TestAuth.buyer(UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(customOrderService);
    }

    @Test
    @DisplayName("400 - service rejections are returned to the client")
    void propagatesServiceRejection() throws Exception {
        UUID userId = UUID.randomUUID();
        when(customOrderService.create(eq(userId), any(CustomOrderRequest.class), anyList()))
                .thenThrow(ArtelierException.badRequest("Too many images"));

        mockMvc.perform(multipart("/custom-orders")
                        .file(dataPart("{\"description\": \"A walnut bowl\"}"))
                        .file(imagePart())
                        .with(TestAuth.buyer(userId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("401 - anonymous requests are rejected")
    void requiresAuthentication() throws Exception {
        mockMvc.perform(multipart("/custom-orders")
                        .file(dataPart("{\"description\": \"A walnut bowl\"}")))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(customOrderService);
    }
}
