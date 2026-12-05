package com.artelier.api.order.mapper;

import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.order.entity.Order;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct mapper converting {@link Order} entities to {@link OrderResponse}
 * DTOs.
 *
 * <p>The {@code items} collection is converted element-by-element using the
 * dedicated {@link OrderItemMapper}, which is pulled in through the
 * {@code uses} attribute. The remaining fields share the same name and type on
 * both sides and are copied automatically by MapStruct.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component} (via
 * {@code componentModel = "spring"}), so it can be injected like any other
 * Spring bean.</p>
 *
 * @see Order
 * @see OrderResponse
 * @see OrderItemMapper
 */
@Mapper(
        componentModel = "spring",
        uses = {OrderItemMapper.class}
)
public interface OrderMapper {

    /**
     * Converts an order entity to its response DTO, including its line items.
     *
     * @param order the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    @Mapping(source = "items", target = "items")
    OrderResponse toResponse(Order order);
}