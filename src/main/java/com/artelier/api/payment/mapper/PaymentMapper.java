package com.artelier.api.payment.mapper;

import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.payment.entity.Payment;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct mapper converting {@link Payment} entities to
 * {@link PaymentResponse} DTOs.
 *
 * <p>Only the {@code orderId} needs an explicit mapping: the rest of the fields
 * (id, reference, status, amount, paymentMethod, redirectUrl, paidAt) share the
 * same name and type on both sides, so MapStruct generates the assignments
 * automatically. {@code wompiTransactionId} is also copied as-is.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component} (via
 * {@code componentModel = "spring"}), so it can be injected like any other
 * Spring bean.</p>
 *
 * @see Payment
 * @see PaymentResponse
 */
@Mapper(componentModel = "spring")
public interface PaymentMapper {

    /**
     * Converts a payment entity to its response DTO.
     *
     * @param payment the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    @Mapping(source = "order.id", target = "orderId")
    PaymentResponse toResponse(Payment payment);
}