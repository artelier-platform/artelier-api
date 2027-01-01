package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.response.ProductImageResponse;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.entity.ProductImage;
import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for managing the lifecycle of {@link ProductImage} entities
 * and their backing Cloudinary assets.
 *
 * <p>Owns the product-specific image rules: validation of the upload plan,
 * pairing files with per-file metadata, enforcing a single primary image,
 * mapping Cloudinary responses to {@link ProductImage} entities, and linking
 * images to a product. The low-level Cloudinary batch upload, compensation,
 * and batch deletion are delegated to the shared
 * {@link com.artelier.api.shared.upload.CloudinaryBatchUploader}.</p>
 */
public interface ProductImageService {

    /**
     * Uploads the given files and attaches the resulting images to
     * {@code product}.
     *
     * <p>Every file is validated before any upload starts. The resulting plan
     * guarantees exactly one primary image when at least one file is provided.
     * If an upload fails partway through, the assets already uploaded are
     * deleted before the exception is rethrown. On success, the images are
     * linked to the product and added to its collection; the caller is
     * responsible for persisting the product.</p>
     *
     * @param product  the product to attach the images to; must not be {@code null}
     * @param files    the uploaded files; may be {@code null} or empty
     * @param metadata the per-file metadata, paired with {@code files} by index;
     *                 may be {@code null} or shorter than {@code files}
     * @return the response DTOs of the attached images, in plan order;
     *         never {@code null}, possibly empty
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 400 Bad Request} if a file is invalid or more than one
     *         image is marked as primary
     */
    List<ProductImageResponse> attachImages(Product product,
                                            List<MultipartFile> files,
                                            List<ProductImageRequest> metadata);

    /**
     * Replaces every image of {@code product} with the given files.
     *
     * <p>Uploads the new images first, outside the collection mutation, so a
     * failure during upload leaves the product's current images untouched.
     * Only when the whole upload succeeds does it snapshot the old images,
     * clear the collection, attach the new images, and delete the replaced
     * Cloudinary assets.</p>
     *
     * @param product  the product whose images are being replaced; must not be {@code null}
     * @param files    the new files; must not be {@code null} or empty
     * @param metadata the per-file metadata, paired with {@code files} by index;
     *                 may be {@code null} or shorter than {@code files}
     * @return the response DTOs of the new images, in plan order;
     *         never {@code null}, possibly empty
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 400 Bad Request} if a file is invalid or more than one
     *         image is marked as primary
     */
    List<ProductImageResponse> replaceImages(Product product,
                                             List<MultipartFile> files,
                                             List<ProductImageRequest> metadata);

    /**
     * Deletes the Cloudinary assets referenced by the given image entities.
     *
     * <p>Best-effort: failures are logged and swallowed.</p>
     *
     * @param images the images whose assets should be deleted; may be {@code null} or empty
     */
    void deleteAssets(List<ProductImage> images);

    /**
     * Deletes a single image associated with the given product.
     *
     * <p>Removes the image from the product collection and schedules
     * its Cloudinary asset deletion after the transaction commits.</p>
     *
     * @param product the product that owns the image; must not be {@code null}
     * @param imageId the image identifier to delete; must not be {@code null}
     * @throws ArtelierException with {@code 404 Not Found} if the image
     *         does not belong to the given product
     */
    void deleteImage(Product product, UUID imageId);
}