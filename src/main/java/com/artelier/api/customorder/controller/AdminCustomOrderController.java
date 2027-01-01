package com.artelier.api.customorder.controller;

import com.artelier.api.customorder.dto.request.CustomOrderStatusRequest;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.service.CustomOrderService;
import com.artelier.api.shared.dto.AppResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/admin/custom-orders")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Custom orders")
public class AdminCustomOrderController {

    private final CustomOrderService customOrderService;

    @GetMapping
    @Operation(operationId = "listCustomOrders", summary = "List custom orders")
    public ResponseEntity<AppResponse<Page<CustomOrderResponse>>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) CustomOrderStatus status,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Custom orders retrieved", customOrderService.list(search, status, pageable)));
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getCustomOrder", summary = "Custom order detail")
    public ResponseEntity<AppResponse<CustomOrderResponse>> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(AppResponse.success(
                "Custom order retrieved", customOrderService.getById(id)));
    }

    @PatchMapping("/{id}/status")
    @Operation(operationId = "updateCustomOrderStatus", summary = "Change custom order status")
    public ResponseEntity<AppResponse<CustomOrderResponse>> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody CustomOrderStatusRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Custom order updated", customOrderService.updateStatus(id, request.status())));
    }
}
