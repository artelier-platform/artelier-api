package com.artelier.api.banner.mapper;

import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.entity.Banner;
import org.mapstruct.Mapper;

/**
 * MapStruct mapper converting {@link Banner} entities to
 * {@link BannerResponse} DTOs.
 *
 * <p>The {@code items} collection is converted element-by-element using the
 * dedicated {@link ItemBannerMapper}, which is pulled in through the
 * {@code uses} attribute. The remaining fields share the same name and type on
 * both sides and are copied automatically.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component}, so it can be injected like
 * any other Spring bean.</p>
 *
 * @see Banner
 * @see BannerResponse
 * @see ItemBannerMapper
 */
@Mapper(
        componentModel = "spring",
        uses = ItemBannerMapper.class
)
public interface BannerMapper {

    /**
     * Converts a banner entity to its response DTO, including its items.
     *
     * @param banner the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    BannerResponse toResponse(Banner banner);
}