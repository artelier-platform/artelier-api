package com.artelier.api.integration.cloudinary.service.impl;

import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.exception.CloudinaryUploadException;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/**
 * Default {@link CloudinaryService} implementation backed by the Cloudinary SDK.
 *
 * <p>The {@link Cloudinary} client is a Spring bean created by
 * {@link com.artelier.api.integration.cloudinary.config.CloudinaryConfig} and
 * configured with the credentials from
 * {@link com.artelier.api.shared.config.properties.CloudinaryProperties}.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CloudinaryServiceImpl implements CloudinaryService {

    /**
     * Default folder used when the caller does not supply one.
     */
    static final String PRODUCTS_FOLDER = "artelier/products";

    private static final String RESOURCE_TYPE = "resource_type";
    private static final String INVALIDATE = "invalidate";
    private static final String FOLDER = "folder";

    private final Cloudinary cloudinary;
    private final ObjectMapper objectMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    public CloudinaryUploadResponse upload(MultipartFile file) {
        return upload(file, PRODUCTS_FOLDER);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CloudinaryUploadResponse upload(MultipartFile file, String folder) {
        return upload(file, folder, RESOURCE_IMAGE);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Reads the multipart file into memory before uploading and maps the
     * Cloudinary SDK response into {@link CloudinaryUploadResponse}.
     *
     * @throws CloudinaryUploadException if reading the file or uploading to
     *                                   Cloudinary fails
     */
    @Override
    public CloudinaryUploadResponse upload(
            MultipartFile file,
            String folder,
            String resourceType
    ) {
        byte[] bytes = readBytes(file);

        try {
            Map<?, ?> result = cloudinary.uploader().upload(
                    bytes,
                    ObjectUtils.asMap(
                            FOLDER, folder,
                            RESOURCE_TYPE, resourceType
                    )
            );

            log.info(
                    "Cloudinary upload successful: {} ({}, folder: {})",
                    file.getOriginalFilename(),
                    resourceType,
                    folder
            );

            return objectMapper.convertValue(result, CloudinaryUploadResponse.class);

        } catch (IOException | RuntimeException e) {
            throw CloudinaryUploadException.of(
                    "Cloudinary upload failed for file: "
                            + file.getOriginalFilename(),
                    e
            );
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Ignores blank or {@code null} public IDs and logs a warning instead
     * of failing the caller if Cloudinary rejects or cannot complete deletion.
     */
    @Override
    public void delete(String publicId, String resourceType) {
        if (publicId == null || publicId.isBlank()) {
            return;
        }

        try {
            cloudinary.uploader().destroy(
                    publicId,
                    ObjectUtils.asMap(
                            RESOURCE_TYPE, resourceType,
                            INVALIDATE, true
                    )
            );

            log.info("Cloudinary asset {} ({}) deleted", publicId, resourceType);

        } catch (IOException | RuntimeException e) {
            log.warn(
                    "Could not delete Cloudinary asset {} ({}): {}",
                    publicId,
                    resourceType,
                    e.getMessage()
            );
        }
    }

    /**
     * Reads the bytes of the uploaded file, wrapping the checked
     * {@link IOException} into a {@link CloudinaryUploadException}.
     *
     * @param file the uploaded file
     * @return the file contents
     */
    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw CloudinaryUploadException.of(
                    "Failed to read file bytes before upload: "
                            + file.getOriginalFilename(),
                    e
            );
        }
    }
}