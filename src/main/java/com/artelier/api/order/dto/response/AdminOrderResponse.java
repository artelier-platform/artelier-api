package com.artelier.api.order.dto.response;

import com.artelier.api.order.enums.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Order as seen by an administrator, including customer data.
 *
 * @param id              order identifier
 * @param status          current status
 * @param customerName    buyer's full name
 * @param customerEmail   email captured at checkout
 * @param contactPhone    order contact phone; may be {@code null}
 * @param subtotal        sum of the line items
 * @param shippingCost    {@code total - subtotal}
 * @param total           amount charged
 * @param shippingAddress delivery address
 * @param notes           buyer notes; may be {@code null}
 * @param trackingGuide   shipping guide; {@code null} until shipped
 * @param createdAt       creation instant
 * @param items           line items
 */
@Schema(description = "Order with customer data, for administrators")
public record AdminOrderResponse(
        UUID id,
        OrderStatus status,
        String customerName,
        String customerEmail,
        String contactPhone,
        BigDecimal subtotal,
        BigDecimal shippingCost,
        BigDecimal total,
        String shippingAddress,
        String notes,
        String trackingGuide,
        Instant createdAt,
        List<OrderItemResponse> items
) {
}
