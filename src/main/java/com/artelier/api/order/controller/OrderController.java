package com.artelier.api.order.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.order.dto.request.OrderRequest;
import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.service.OrderService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.security.PrincipalUtils;
import com.artelier.api.shared.swagger.SwaggerExamples;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@RestController
@RequestMapping("/orders")
@SecurityRequirement(name = "bearerAuth")
@Tag(
        name = "Orders",
        description = """
                Order management and purchase flow. All endpoints require a Bearer JWT.
                ## Status flow
                | Transition | Triggered by | Who |
                |------------|--------------|-----|
                | → `PENDING_PAYMENT` | Order created | Buyer |
                | `PENDING_PAYMENT` → `PROCESSING` | Payment initiated via Wompi | System |
                | `PROCESSING` → `PAID` | Wompi webhook: `APPROVED` | System |
                | `PROCESSING` → `PENDING_PAYMENT` | Wompi webhook: `DECLINED` / `VOIDED` | System |
                | `PAID` → `SHIPPED` | Manual status update | Admin only |
                | `PENDING_PAYMENT` → `CANCELLED` | Manual status update | Buyer only (own order) |
                ## Roles
                | Endpoint | ADMIN | BUYER |
                |----------|-------|-------|
                | `POST /orders` | — | Creates a new order |
                | `GET /orders/my` | Own orders | Own orders |
                | `GET /orders` | **All** orders | Only their own |
                | `GET /orders/{id}` | Any order | Own orders only |
                | `PATCH /orders/{id}/status` | `PAID → SHIPPED` | `PENDING_PAYMENT → CANCELLED` (own order) |
                """
)
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    @Operation(
            operationId = "createOrder",
            summary = "Create order",
            description = """
                    Creates a new order from the provided items and sets it to `PENDING_PAYMENT`.
                    Stock is validated at creation time (`UNLIMITED` skipped; `AVAILABLE` /
                    `MADE_TO_ORDER` must have enough units). `unitPrice` is captured now.
                    Next step: `POST /payments/orders/{orderId}` to initiate Wompi payment.
                    """
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "Items, shipping address, and optional notes",
            required = true,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = OrderRequest.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_REQUEST)))
    @ApiResponse(responseCode = "200", description = "Order created — status is PENDING_PAYMENT",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.OrderResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_CREATED)))
    public ResponseEntity<AppResponse<OrderResponse>> createOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody OrderRequest request
    ) {
        UUID userId = PrincipalUtils.requireUserId(principal);
        return ResponseEntity.ok(AppResponse.success(
                "Order created successfully",
                orderService.createOrder(request, userId)
        ));
    }

    @GetMapping("/my")
    @Operation(
            operationId = "getMyOrders",
            summary = "Get my orders",
            description = "Full order history of the authenticated user, most recent first. All roles; each user sees only their own orders."
    )
    @ApiResponse(responseCode = "200", description = "Order history retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.OrderListResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_LIST)))
    public ResponseEntity<AppResponse<List<OrderResponse>>> getMyOrders(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        UUID userId = PrincipalUtils.requireUserId(principal);
        return ResponseEntity.ok(AppResponse.success(
                "Orders fetched",
                orderService.getMyOrders(userId)
        ));
    }

    @GetMapping
    @Operation(
            operationId = "listOrders",
            summary = "List orders",
            description = """
                    Paginated orders, filtered by role: `ADMIN` sees all, `BUYER` sees only their own.
                    Optional `status` filter. Standard Spring Data `page`, `size`, `sort` params.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Orders retrieved — content filtered by role",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.OrderPageResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_PAGE)))
    public ResponseEntity<AppResponse<Page<OrderResponse>>> getAllOrders(
            @RequestParam(required = false) OrderStatus status,
            @ParameterObject Pageable pageable,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Orders fetched",
                orderService.getAllOrders(status, pageable, principal.getUser())
        ));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'BUYER')")
    @Operation(
            operationId = "updateOrderStatus",
            summary = "Update order status",
            description = """
                    Allowed transitions by role: `ADMIN` `PAID → SHIPPED`; `BUYER` own `PENDING_PAYMENT → CANCELLED`.
                    Any other transition is rejected. Payment-flow transitions are system-only.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Order status updated",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.OrderResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_STATUS_UPDATED)))
    @ApiResponse(responseCode = "403", description = "Access denied to this order",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.ACCESS_DENIED)))
    @ApiResponse(responseCode = "404", description = "Order not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_NOT_FOUND)))
    public ResponseEntity<AppResponse<OrderResponse>> updateStatus(
            @PathVariable UUID id,
            @RequestParam OrderStatus status,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Order status updated",
                orderService.updateOrderStatus(id, status, principal.getUser())
        ));
    }

    @GetMapping("/{id}")
    @Operation(
            operationId = "getOrderById",
            summary = "Get order by ID",
            description = "Returns a specific order. `ADMIN` any; `BUYER` only their own."
    )
    @ApiResponse(responseCode = "200", description = "Order found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.OrderResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_DETAIL)))
    @ApiResponse(responseCode = "403", description = "Access denied to this order",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.ACCESS_DENIED)))
    @ApiResponse(responseCode = "404", description = "Order not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.ORDER_NOT_FOUND)))
    public ResponseEntity<AppResponse<OrderResponse>> getById(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Order fetched",
                orderService.getOrderById(id, principal.getUser())
        ));
    }
}