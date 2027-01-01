package com.artelier.api.catalog.service.impl;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.response.ProductImageResponse;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.entity.ProductImage;
import com.artelier.api.catalog.exception.ProductImageNotFoundException;
import com.artelier.api.catalog.mapper.ProductImageMapper;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.ProductImageService;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.transaction.AfterCommitExecutor;
import com.artelier.api.shared.upload.CloudinaryBatchUploader;
import com.artelier.api.shared.upload.FileMetadataPair;
import com.artelier.api.shared.upload.ImageValidator;
import com.artelier.api.shared.upload.UploadPairingUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Default {@link ProductImageService} implementation.
 *
 * <p>Owns the product-specific image logic: building the upload plan,
 * enforcing a single primary image, mapping Cloudinary responses to
 * {@link ProductImage} entities, linking images to the product, and deciding
 * the replacement order. The batch upload, compensation, and batch deletion
 * are delegated to {@link CloudinaryBatchUploader}.</p>
 */
@Service
@RequiredArgsConstructor
public class ProductImageServiceImpl implements ProductImageService {

    private static final int MAX_PRODUCT_IMAGES = 8;

    private final ProductImageMapper productImageMapper;
    private final ProductRepository productRepository;
    private final CloudinaryBatchUploader cloudinaryBatchUploader;

    // -------------------------------------------------------------------------
    // Public operations
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public List<ProductImageResponse> attachImages(
            Product product,
            List<MultipartFile> files,
            List<ProductImageRequest> metadata
    ) {
        List<ImagePlan> plan = planImages(files, metadata);
        if (plan.isEmpty()) {
            return List.of();
        }

        List<ProductImage> newImages = uploadPlan(plan);
        attachToProduct(product, newImages);

        return newImages.stream()
                .map(productImageMapper::toResponse)
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<ProductImageResponse> replaceImages(
            Product product,
            List<MultipartFile> files,
            List<ProductImageRequest> metadata
    ) {
        List<ImagePlan> plan = planImages(files, metadata);
        if (plan.isEmpty()) {
            return List.of();
        }

        List<ProductImage> newImages = uploadPlan(plan);

        List<String> oldPublicIds = product.getImages().stream()
                .map(ProductImage::getCloudinaryId)
                .filter(Objects::nonNull)
                .toList();

        product.getImages().clear();
        productRepository.flush();

        attachToProduct(product, newImages);

        AfterCommitExecutor.run(() -> cloudinaryBatchUploader.deleteAll(oldPublicIds));

        return newImages.stream()
                .map(productImageMapper::toResponse)
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    public void deleteAssets(List<ProductImage> images) {
        if (images == null || images.isEmpty()) {
            return;
        }
        List<String> publicIds = images.stream()
                .map(ProductImage::getCloudinaryId)
                .toList();
        AfterCommitExecutor.run(() -> cloudinaryBatchUploader.deleteAll(publicIds));
    }

    /** {@inheritDoc} */
    @Override
    public void deleteImage(Product product, UUID imageId) {
        List<ProductImage> productImages = product.getImages();
        ProductImage target = productImages.stream()
                .filter(img -> imageId.equals(img.getId()))
                .findFirst()
                .orElseThrow(() -> ProductImageNotFoundException.byId(imageId));

        String cloudinaryId = target.getCloudinaryId();
        productImages.remove(target);

        if (cloudinaryId != null && !cloudinaryId.isBlank()) {
            AfterCommitExecutor.run(() -> cloudinaryBatchUploader.deleteAll(List.of(cloudinaryId)));
        }
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    /** A file together with the metadata that applies to it. */
    private record ImagePlan(MultipartFile file, boolean primary, int sortOrder) {
    }

    /**
     * Validates every file and pairs it with its metadata before anything is
     * uploaded, so a bad request never leaves orphaned assets. Returns the
     * final plan, guaranteeing exactly one primary when there is at least one
     * image.
     */
    private List<ImagePlan> planImages(
            List<MultipartFile> files,
            List<ProductImageRequest> metadata
    ) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }

        if (files.size() > MAX_PRODUCT_IMAGES) {
            throw ArtelierException.badRequest(
                    "A product cannot have more than 8 images"
            );
        }

        files.forEach(ImageValidator::validate);

        List<FileMetadataPair<ProductImageRequest>> pairs =
                UploadPairingUtils.pair(files, metadata);

        List<ImagePlan> plan = new ArrayList<>(pairs.size());
        for (int i = 0; i < pairs.size(); i++) {
            FileMetadataPair<ProductImageRequest> pair = pairs.get(i);
            ProductImageRequest meta = pair.metadata();

            boolean primary = meta != null && Boolean.TRUE.equals(meta.isPrimary());
            int sortOrder = (meta != null && meta.sortOrder() != null) ? meta.sortOrder() : i;

            plan.add(new ImagePlan(pair.file(), primary, sortOrder));
        }

        long primaries = plan.stream().filter(ImagePlan::primary).count();
        if (primaries > 1) {
            throw ArtelierException.badRequest("Only one image can be the primary one");
        }
        if (primaries == 0) {
            ImagePlan first = plan.getFirst();
            plan.set(0, new ImagePlan(first.file(), true, first.sortOrder()));
        }
        return plan;
    }

    /**
     * Uploads the files of the given plan through the shared batch uploader
     * and maps the Cloudinary responses to {@link ProductImage} entities.
     *
     * <p>The batch uploader compensates the assets already uploaded if any
     * upload fails, so this method does not need its own try/catch.</p>
     */
    private List<ProductImage> uploadPlan(List<ImagePlan> plan) {
        List<MultipartFile> orderedFiles = plan.stream()
                .map(ImagePlan::file)
                .toList();

        List<CloudinaryUploadResponse> uploads =
                cloudinaryBatchUploader.uploadAll(orderedFiles);
        deleteIfNotCommitted(uploads);

        try {
            List<ProductImage> images = new ArrayList<>(plan.size());
            for (int i = 0; i < plan.size(); i++) {
                ImagePlan p = plan.get(i);
                CloudinaryUploadResponse uploaded = uploads.get(i);
                images.add(productImageMapper.toEntity(uploaded, p.primary(), p.sortOrder()));
            }
            return images;
        } catch (RuntimeException e) {
            List<String> publicIds = uploads.stream()
                    .map(CloudinaryUploadResponse::getPublicId)
                    .toList();
            cloudinaryBatchUploader.deleteAll(publicIds);
            throw e;
        }
    }

    /** Deletes uploaded assets if the active transaction rolls back. */
    private void deleteIfNotCommitted(List<CloudinaryUploadResponse> uploads) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        List<String> publicIds = uploads.stream()
                .map(CloudinaryUploadResponse::getPublicId)
                .toList();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    cloudinaryBatchUploader.deleteAll(publicIds);
                }
            }
        });
    }

    /**
     * Links the given images to the product by setting the owning side and
     * adding them to the product's collection, keeping both sides of the
     * association in sync so Hibernate's cascade and orphan removal behave as
     * expected.
     */
    private void attachToProduct(Product product, List<ProductImage> images) {
        for (ProductImage image : images) {
            image.setProduct(product);
            product.getImages().add(image);
        }
    }
}