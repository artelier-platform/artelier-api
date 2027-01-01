package com.artelier.api.order.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Payload to mark an order as shipped.
 *
 * @param trackingGuide shipping guide number given by the carrier
 */
@Schema(description = "Request payload to mark an order as shipped")
public record ShipOrderRequest(

        @Schema(description = "Shipping guide number", example = "GU-123456789",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank
        @Size(max = 50)
        String trackingGuide
) {
}
