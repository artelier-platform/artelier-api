package com.artelier.api.customorder.dto.request;

import com.artelier.api.customorder.enums.CustomOrderStatus;
import jakarta.validation.constraints.NotNull;

public record CustomOrderStatusRequest(
        @NotNull CustomOrderStatus status
) {
}
