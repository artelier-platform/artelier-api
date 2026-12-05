package com.artelier.api.catalog.mapper;

import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.entity.Category;
import org.mapstruct.Mapper;

/**
 * MapStruct mapper converting {@link Category} entities to
 * {@link CategoryResponse} DTOs.
 *
 * <p>All fields share the same name and type on both sides, so MapStruct
 * generates the assignments automatically. The mapper is stateless and
 * thread-safe; MapStruct generates an implementation annotated with
 * {@code @Component}, so it can be injected like any other Spring bean.</p>
 *
 * @see Category
 * @see CategoryResponse
 */
@Mapper(componentModel = "spring")
public interface CategoryMapper {

    /**
     * Converts a category entity to its response DTO.
     *
     * @param category the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    CategoryResponse toResponse(Category category);
}