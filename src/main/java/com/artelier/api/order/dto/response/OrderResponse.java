package com.artelier.api.order.dto.response;

import com.artelier.api.order.enums.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response payload representing an order and its line items.
 *
 * @param id              unique identifier of the order
 * @param status          current status of the order
 * @param subtotal        subtotal of the order before taxes and shipping
 * @param total           total of the order including taxes and shipping
 * @param shippingAddress shipping address for the order
 * @param notes           optional order notes
 * @param createdAt       creation timestamp
 * @param items           list of line items in the order
 */
@SuppressWarnings("unused")
@Builder
@Schema(
        name = "OrderResponse",
        description = "Represents an order response"
)
public record OrderResponse(

        @Schema(
                description = "Order UUID",
                example = "550e8400-e29b-41d4-a716-446655440000",
                format = "uuid",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        UUID id,

        @Schema(
                description = "Current status of the order",
                example = "PENDING_PAYMENT",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        OrderStatus status,

        @Schema(
                description = "Subtotal amount",
                example = "59.98",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        BigDecimal subtotal,

        @Schema(
                description = "Total amount including taxes and shipping",
                example = "59.98",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        BigDecimal total,

        @Schema(
                description = "Shipping address",
                example = "Cra 123 #45-67, Bogotá, Colombia",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        String shippingAddress,

        @Schema(
                description = "Optional notes",
                example = "Leave at the door",
                nullable = true
        )
        String notes,

        @Schema(
                description = "Order creation timestamp",
                example = "2026-05-04T15:30:00Z",
                format = "date-time",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        Instant createdAt,

        @Schema(
                description = "List of items in the order",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        List<OrderItemResponse> items

) {}