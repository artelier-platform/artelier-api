package com.artelier.api.integration.cloudinary.service;

import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import org.springframework.web.multipart.MultipartFile;

/**
 * Service contract for interacting with Cloudinary to upload and delete media
 * assets.
 *
 * @see com.artelier.api.integration.cloudinary.service.impl.CloudinaryServiceImpl
 */
public interface CloudinaryService {

    /** Cloudinary resource type for images. */
    String RESOURCE_IMAGE = "image";

    /** Cloudinary resource type for non-image files. */
    String RESOURCE_RAW = "raw";

    /**
     * Uploads a file to the default products folder configured in
     * {@code CloudinaryServiceImpl}.
     *
     * @param file the file to upload; must not be {@code null}
     * @return the Cloudinary upload response
     */
    CloudinaryUploadResponse upload(MultipartFile file);

    /**
     * Uploads a file to the given folder.
     *
     * @param file   the file to upload; must not be {@code null}
     * @param folder the target folder inside the Cloudinary account
     * @return the Cloudinary upload response
     */
    CloudinaryUploadResponse upload(MultipartFile file, String folder);

    /**
     * Uploads a file to the specified folder in Cloudinary.
     *
     * @param file         the multipart file to upload; must not be {@code null} or empty
     * @param folder       the destination folder path in Cloudinary (e.g., {@code "artelier/banners"})
     * @param resourceType the Cloudinary resource type controlling handling (e.g., {@code "image"} or {@code "raw"})
     * @return metadata for the uploaded asset, including its secure URL and public ID
     */
    CloudinaryUploadResponse upload(
            MultipartFile file,
            String folder,
            String resourceType
    );

    /**
     * Deletes a Cloudinary asset.
     *
     * <p>Failures are logged and swallowed: deletion is considered best-effort
     * so callers can rely on this method not to break their flow when the
     * remote delete fails.</p>
     *
     * @param publicId     the Cloudinary public id of the asset
     * @param resourceType the Cloudinary resource type ({@link #RESOURCE_IMAGE}
     *                     or {@link #RESOURCE_RAW})
     */
    void delete(String publicId, String resourceType);
}