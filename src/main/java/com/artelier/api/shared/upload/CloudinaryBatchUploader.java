package com.artelier.api.shared.upload;

import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * Uploads a batch of files to Cloudinary and compensates the assets already
 * uploaded if any upload fails.
 *
 * <p>Does not know about entities or domain rules: it only returns the
 * Cloudinary upload responses, in input order, and deletes the assets it
 * uploaded if the batch fails partway through.</p>
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class CloudinaryBatchUploader {

    private final CloudinaryService cloudinaryService;

    /**
     * Uploads every file and returns the responses in input order.
     *
     * <p>If an upload fails, the assets already uploaded are deleted before the
     * exception is rethrown, so no orphaned assets are left in Cloudinary.</p>
     *
     * @param files the files to upload; must not be {@code null}
     * @return the upload responses, in input order; never {@code null}
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<CloudinaryUploadResponse> uploadAll(List<MultipartFile> files) {
        List<CloudinaryUploadResponse> responses = new ArrayList<>(files.size());
        List<String> uploadedIds = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                CloudinaryUploadResponse uploaded = cloudinaryService.upload(file);
                uploadedIds.add(uploaded.getPublicId());
                responses.add(uploaded);
            }
            return responses;
        } catch (RuntimeException e) {
            deleteAll(uploadedIds);
            throw e;
        }
    }

    /** Same as {@link #uploadAll(List)}, storing the assets in the given Cloudinary folder. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<CloudinaryUploadResponse> uploadAll(List<MultipartFile> files, String folder) {
        List<CloudinaryUploadResponse> responses = new ArrayList<>(files.size());
        List<String> uploadedIds = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                CloudinaryUploadResponse uploaded = cloudinaryService.upload(file, folder);
                uploadedIds.add(uploaded.getPublicId());
                responses.add(uploaded);
            }
            return responses;
        } catch (RuntimeException e) {
            deleteAll(uploadedIds);
            throw e;
        }
    }

    /**
     * Deletes the given Cloudinary assets, best-effort.
     *
     * @param publicIds the {@code publicId}s to delete; may be {@code null} or empty
     */
    public void deleteAll(List<String> publicIds) {
        if (publicIds == null) return;
        for (String publicId : publicIds) {
            try {
                cloudinaryService.delete(publicId, CloudinaryService.RESOURCE_IMAGE);
            } catch (RuntimeException e) {
                log.warn("Could not delete Cloudinary asset {}", publicId, e);
            }
        }
    }
}
