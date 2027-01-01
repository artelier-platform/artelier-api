package com.artelier.api.customorder.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CustomOrderRequest(
        @NotBlank @Size(max = 2000) String description
) {
}
