package com.artelier.api.customorder.dto.response;

import com.artelier.api.customorder.entity.CustomOrder;
import com.artelier.api.customorder.entity.CustomOrderImage;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.user.entity.User;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CustomOrderResponse(
        UUID id,
        String description,
        CustomOrderStatus status,
        Instant createdAt,
        Instant updatedAt,
        List<String> imageUrls,
        Customer customer
) {

    public record Customer(
            UUID id,
            String firstName,
            String lastName,
            String email,
            String phoneCountryCode,
            String phoneNumber
    ) {
    }

    /** Must be called inside a transaction: it reads lazy associations. */
    public static CustomOrderResponse from(CustomOrder order) {
        User user = order.getUser();
        return new CustomOrderResponse(
                order.getId(),
                order.getDescription(),
                order.getStatus(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getImages().stream().map(CustomOrderImage::getUrl).toList(),
                new Customer(
                        user.getId(),
                        user.getFirstName(),
                        user.getLastName(),
                        user.getPrimaryEmail().orElse(null),
                        user.getPhoneCountryCode(),
                        user.getPhoneNumber()));
    }
}
