package com.artelier.api.order.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Response payload representing a single line item of an order.
 *
 * @param productId   identifier of the product
 * @param productName name of the product at the time of the request
 * @param quantity    number of units ordered
 * @param unitPrice   unit price captured when the order was created
 * @param customNotes optional customization notes for the item
 */
@Schema(description = "Represents a single item in an order response")
public record OrderItemResponse(

        @Schema(
                description = "Product UUID",
                example = "550e8400-e29b-41d4-a716-446655440000"
        )
        UUID productId,

        @Schema(
                description = "Product name",
                example = "Handmade Ceramic Mug"
        )
        String productName,

        @Schema(
                description = "Quantity ordered",
                example = "2"
        )
        int quantity,

        @Schema(
                description = "Unit price at the time of purchase",
                example = "29.99"
        )
        BigDecimal unitPrice,

        @Schema(
                description = "Optional notes for this item",
                example = "Gift wrap this item"
        )
        String customNotes

) {
}