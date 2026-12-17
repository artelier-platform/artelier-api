package com.artelier.api.catalog.mapper;

import com.artelier.api.catalog.dto.response.ProductImageResponse;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.entity.ProductImage;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct mapper converting between {@link ProductImage} entities and their
 * corresponding DTOs and upload results.
 *
 * <p>All response fields share the same name and type on both sides, so
 * MapStruct generates the assignments automatically. The mapper is stateless
 * and thread-safe; MapStruct generates an implementation annotated with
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

    /**
     * Builds a new {@link ProductImage} from a successful Cloudinary upload and
     * the metadata that applies to that file.
     *
     * <p>The Cloudinary {@code secureUrl} becomes the persisted {@code url}, and
     * the {@code publicId} becomes the persisted {@code cloudinaryId}, so the
     * asset can be deleted later. The {@code primary} and {@code sortOrder}
     * flags come from the validated image plan, not from Cloudinary. The
     * owning {@link Product} is intentionally left unset: the service links
     * the image to its product once the whole upload plan has succeeded.</p>
     *
     * @param uploaded the Cloudinary upload response; must not be {@code null}
     * @param primary  whether this image is the primary one for the product
     * @param sortOrder the display order of the image within the product
     * @return a new, not-yet-persisted {@link ProductImage} entity
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "url", source = "uploaded.secureUrl")
    @Mapping(target = "cloudinaryId", source = "uploaded.publicId")
    @Mapping(target = "isPrimary", source = "primary")
    @Mapping(target = "sortOrder", source = "sortOrder")
    @Mapping(target = "product", ignore = true)
    ProductImage toEntity(CloudinaryUploadResponse uploaded, boolean primary, int sortOrder);
}