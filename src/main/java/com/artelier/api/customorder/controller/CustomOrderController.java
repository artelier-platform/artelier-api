package com.artelier.api.customorder.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.customorder.dto.request.CustomOrderRequest;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.service.CustomOrderService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.security.PrincipalUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/custom-orders")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Custom orders")
public class CustomOrderController {

    private final CustomOrderService customOrderService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "createCustomOrder", summary = "Request a custom order",
            description = "Multipart: `data` (JSON, required) + `images` (optional, up to 5, 5 MB each).")
    public ResponseEntity<AppResponse<CustomOrderResponse>> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("data") @Valid CustomOrderRequest request,
            @RequestPart(value = "images", required = false) List<MultipartFile> images
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(AppResponse.success(
                "Custom order created",
                customOrderService.create(PrincipalUtils.requireUserId(principal), request, images)));
    }
}
