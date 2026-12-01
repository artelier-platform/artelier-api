package com.artelier.api.catalog.mapper;

import com.artelier.api.catalog.dto.response.ProductImageResponse;
import com.artelier.api.catalog.entity.ProductImage;
import org.mapstruct.Mapper;

/**
 * MapStruct mapper converting {@link ProductImage} entities to
 * {@link ProductImageResponse} DTOs.
 *
 * <p>All fields share the same name and type on both sides, so MapStruct
 * generates the assignments automatically. The mapper is stateless and
 * thread-safe; MapStruct generates an implementation annotated with
 * {@code @Component}, so it can be injected like any other Spring bean.</p>
 *
 * @see ProductImage
 * @see ProductImageResponse
 */
@Mapper(componentModel = "spring")
public interface ProductImageMapper {

    /**
     * Converts a product image entity to its response DTO.
     *
     * @param image the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    ProductImageResponse toResponse(ProductImage image);
}