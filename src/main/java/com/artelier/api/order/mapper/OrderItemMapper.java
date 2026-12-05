package com.artelier.api.order.mapper;

import com.artelier.api.order.dto.response.OrderItemResponse;
import com.artelier.api.order.entity.OrderItem;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct mapper converting {@link OrderItem} entities to
 * {@link OrderItemResponse} DTOs.
 *
 * <p>Only {@code productId} and {@code productName} need an explicit mapping:
 * the remaining fields ({@code quantity}, {@code unitPrice}, {@code customNotes})
 * share the same name and type on both sides and are copied automatically by
 * MapStruct.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component} (via
 * {@code componentModel = "spring"}), so it can be injected like any other
 * Spring bean.</p>
 *
 * @see OrderItem
 * @see OrderItemResponse
 */
@Mapper(componentModel = "spring")
public interface OrderItemMapper {

    /**
     * Converts an order item entity to its response DTO.
     *
     * @param item the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    @Mapping(source = "product.id", target = "productId")
    @Mapping(source = "product.name", target = "productName")
    OrderItemResponse toResponse(OrderItem item);
}