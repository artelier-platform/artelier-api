package com.artelier.api.banner.mapper;

import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.entity.ItemBanner;
import org.mapstruct.Mapper;

/**
 * MapStruct mapper converting {@link ItemBanner} entities to
 * {@link ItemBannerResponse} DTOs.
 *
 * <p>All fields share the same name and type on both sides (including the
 * boolean accessors {@code isActive}, {@code showTitle}, {@code showDescription}
 * and {@code showButton} which MapStruct resolves to their underlying getters),
 * so the implementation is generated without explicit mappings.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component}, so it can be injected like
 * any other Spring bean.</p>
 *
 * @see ItemBanner
 * @see ItemBannerResponse
 */
@Mapper(componentModel = "spring")
public interface ItemBannerMapper {

    /**
     * Converts a banner item entity to its response DTO.
     *
     * @param itemBanner the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    ItemBannerResponse toResponse(ItemBanner itemBanner);
}