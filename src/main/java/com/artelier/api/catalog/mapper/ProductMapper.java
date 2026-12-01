package com.artelier.api.catalog.mapper;

import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.entity.Product;
import org.mapstruct.Mapper;

/**
 * MapStruct mapper converting {@link Product} entities to
 * {@link ProductResponse} DTOs.
 *
 * <p>Pulls in {@link CategoryMapper} and {@link ProductImageMapper} via the
 * {@code uses} attribute so the nested {@code category} and {@code images}
 * fields are converted element-by-element.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component}, so it can be injected like
 * any other Spring bean.</p>
 *
 * @see Product
 * @see ProductResponse
 * @see CategoryMapper
 * @see ProductImageMapper
 */
@Mapper(
        componentModel = "spring",
        uses = {CategoryMapper.class, ProductImageMapper.class}
)
public interface ProductMapper {

    /**
     * Converts a product entity to its response DTO.
     *
     * @param product the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    ProductResponse toResponse(Product product);
}