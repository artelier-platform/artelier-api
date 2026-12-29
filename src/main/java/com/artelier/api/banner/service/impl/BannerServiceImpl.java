package com.artelier.api.banner.service.impl;

import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.entity.Banner;
import com.artelier.api.banner.entity.ItemBanner;
import com.artelier.api.banner.enums.BannerAssetType;
import com.artelier.api.banner.exception.BannerItemNotFoundException;
import com.artelier.api.banner.exception.BannerItemOrderOutOfRangeException;
import com.artelier.api.banner.exception.BannerNotFoundException;
import com.artelier.api.banner.mapper.BannerMapper;
import com.artelier.api.banner.mapper.ItemBannerMapper;
import com.artelier.api.banner.repository.BannerRepository;
import com.artelier.api.banner.service.BannerService;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.shared.upload.ImageValidator;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import com.artelier.api.shared.transaction.AfterCommitExecutor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Default implementation of {@link BannerService} managing banner lifecycles,
 * item ordering, asset uploads, and post-commit Cloudinary cleanup.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class BannerServiceImpl implements BannerService {

    private static final String BANNER_FOLDER = "artelier/banners";
    private static final String BANNER_FOLDER_PREFIX = BANNER_FOLDER + "/";

    private static final int MAX_ITEMS = 20;

    private static final long MAX_MODEL_3D_SIZE = 20L * 1024 * 1024;

    private static final String GLB_EXTENSION = ".glb";
    private static final String GLB_MIME_TYPE = "model/gltf-binary";

    private final BannerRepository bannerRepository;
    private final BannerMapper bannerMapper;
    private final ItemBannerMapper itemBannerMapper;
    private final CloudinaryService cloudinaryService;

    /**
     * Value object pairing a Cloudinary publicId with its resource type.
     */
    private record Asset(String publicId, String resourceType) {
    }

    // =========================
    // READ
    // =========================

    /**
     * {@inheritDoc}
     *
     * <p>Filters out inactive items and omits banners that have no active items
     * remaining.
     */
    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> getActiveBanners() {
        return bannerRepository.findByIsActiveTrueOrderByCreatedAtAsc()
                .stream()
                .map(bannerMapper::toResponse)
                .map(this::keepOnlyActiveItems)
                .filter(response -> !response.items().isEmpty())
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> getAllBanners() {
        return bannerRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(bannerMapper::toResponse)
                .toList();
    }

    // =========================
    // UPLOAD
    // =========================

    /**
     * Uploads a banner asset to Cloudinary.
     *
     * <p>The asset type determines its validation rules and Cloudinary resource
     * type. This operation runs outside a database transaction because no
     * database resources should be held while Cloudinary processes the file.
     *
     * @param file      the file to upload; must not be {@code null} or empty
     * @param assetType the expected asset format; must not be {@code null}
     * @return metadata for the uploaded asset
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public UploadedAssetResponse uploadAsset(
            MultipartFile file,
            BannerAssetType assetType
    ) {
        validateUploadRequest(file, assetType);

        String resourceType = resolveResourceType(assetType);

        CloudinaryUploadResponse uploaded = cloudinaryService.upload(
                file,
                BANNER_FOLDER,
                resourceType
        );

        log.info(
                "Banner asset uploaded: type={}, publicId={}",
                assetType,
                uploaded.getPublicId()
        );

        return new UploadedAssetResponse(
                uploaded.getSecureUrl(),
                uploaded.getPublicId()
        );
    }

    /**
     * Maps a {@link BannerAssetType} to its corresponding Cloudinary resource type.
     *
     * @param assetType the banner asset type
     * @return the Cloudinary resource type constant
     */
    private String resolveResourceType(BannerAssetType assetType) {
        if (assetType == BannerAssetType.IMAGE) {
            return CloudinaryService.RESOURCE_IMAGE;
        }
        return CloudinaryService.RESOURCE_RAW;
    }

    /**
     * Validates the upload request before sending the file to Cloudinary.
     *
     * @param file      the uploaded multipart file
     * @param assetType the target asset type
     */
    private void validateUploadRequest(
            MultipartFile file,
            BannerAssetType assetType
    ) {
        if (file == null || file.isEmpty()) {
            throw ArtelierException.badRequest(
                    "The uploaded file cannot be empty"
            );
        }

        if (assetType == null) {
            throw ArtelierException.badRequest(
                    "The asset type must be specified"
            );
        }

        if (assetType == BannerAssetType.IMAGE) {
            ImageValidator.validate(file);
        } else {
            validateModel3d(file);
        }
    }

    /**
     * Validates GLB model uploads.
     *
     * <p>Currently only the binary glTF format (.glb) is supported.
     *
     * @param file the uploaded 3D model file
     */
    private void validateModel3d(MultipartFile file) {
        if (file.getSize() > MAX_MODEL_3D_SIZE) {
            throw ArtelierException.badRequest(
                    "The 3D model cannot exceed 20 MB"
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null
                || !filename.toLowerCase().endsWith(GLB_EXTENSION)) {
            throw ArtelierException.badRequest(
                    "Only GLB 3D models are supported"
            );
        }

        String contentType = file.getContentType();

        if (contentType != null
                && !GLB_MIME_TYPE.equalsIgnoreCase(contentType)
                && !"application/octet-stream".equalsIgnoreCase(contentType)) {
            throw ArtelierException.badRequest(
                    "Invalid MIME type for a GLB model"
            );
        }

        validateGlbSignature(file);
    }

    /**
     * Checks the GLB binary header.
     *
     * <p>A valid GLB file starts with the ASCII magic value "glTF".
     *
     * @param file the uploaded GLB file
     */
    private void validateGlbSignature(MultipartFile file) {
        try {
            byte[] header = file.getBytes();

            if (header.length < 12
                    || header[0] != 'g'
                    || header[1] != 'l'
                    || header[2] != 'T'
                    || header[3] != 'F') {
                throw ArtelierException.badRequest(
                        "The uploaded file is not a valid GLB file"
                );
            }
        } catch (IOException exception) {
            throw ArtelierException.badRequest(
                    "Unable to read the uploaded 3D model"
            );
        }
    }

    // =========================
    // BANNERS
    // =========================

    /**
     * {@inheritDoc}
     */
    @Override
    public BannerResponse createBanner(BannerRequest request) {
        Banner banner = bannerMapper.toEntity(request);

        if (request.items() != null) {
            request.items().forEach(itemRequest ->
                    banner.addItem(itemBannerMapper.toEntity(itemRequest))
            );
        }

        normalizeOrder(getOrderedItems(banner));

        Banner savedBanner = bannerRepository.save(banner);

        log.info(
                "Banner created successfully with id {}",
                savedBanner.getId()
        );

        return bannerMapper.toResponse(savedBanner);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void updateBannerStatus(UUID bannerId, boolean isActive) {
        Banner banner = findBanner(bannerId);
        banner.setActive(isActive);

        log.info(
                "Banner {} status changed to {}",
                bannerId,
                isActive
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>Schedules Cloudinary deletion for all item assets after the
     * transaction commits.
     */
    @Override
    public void deleteBanner(UUID bannerId) {
        Banner banner = findBannerForUpdate(bannerId);

        List<Asset> assets = banner.getItems()
                .stream()
                .flatMap(item -> assetsOf(item).stream())
                .toList();

        bannerRepository.delete(banner);
        deleteAssetsAfterCommit(assets);

        log.info("Banner {} deleted successfully", bannerId);
    }

    // =========================
    // ITEMS
    // =========================

    /**
     * {@inheritDoc}
     */
    @Override
    public ItemBannerResponse addItem(
            UUID bannerId,
            ItemBannerRequest request
    ) {
        Banner banner = findBannerForUpdate(bannerId);

        List<ItemBanner> items = getOrderedItems(banner);

        validateItemLimit(items.size());

        ItemBanner item = itemBannerMapper.toEntity(request);
        item.setSortOrder(items.size() + 1);

        banner.addItem(item);
        bannerRepository.flush();

        log.info(
                "Item {} added to banner {} at order {}",
                item.getId(),
                bannerId,
                item.getSortOrder()
        );

        return itemBannerMapper.toResponse(item);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ItemBannerResponse addItem(
            UUID bannerId,
            ItemBannerRequest request,
            int order
    ) {
        Banner banner = findBannerForUpdate(bannerId);

        List<ItemBanner> items = getOrderedItems(banner);

        validateItemLimit(items.size());
        validateInsertionOrder(order, items.size());

        ItemBanner item = itemBannerMapper.toEntity(request);

        items.add(order - 1, item);
        item.setBanner(banner);

        normalizeOrder(items);
        bannerRepository.flush();

        log.info(
                "Item {} inserted in banner {} at order {}",
                item.getId(),
                bannerId,
                order
        );

        return itemBannerMapper.toResponse(item);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Any Cloudinary assets replaced during the update are scheduled for
     * deletion after the transaction commits.
     */
    @Override
    public ItemBannerResponse updateItem(
            UUID bannerId,
            UUID itemId,
            ItemBannerUpdateRequest request
    ) {
        Banner banner = findBanner(bannerId);

        ItemBanner item = findItem(
                bannerId,
                banner.getItems(),
                itemId
        );

        List<Asset> before = assetsOf(item);

        itemBannerMapper.updateEntity(request, item);

        List<Asset> after = assetsOf(item);

        List<Asset> orphaned = before.stream()
                .filter(asset -> !after.contains(asset))
                .toList();

        deleteAssetsAfterCommit(orphaned);

        log.info(
                "Item {} updated in banner {}",
                itemId,
                bannerId
        );

        return itemBannerMapper.toResponse(item);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void updateItemStatus(
            UUID bannerId,
            UUID itemId,
            boolean isActive
    ) {
        Banner banner = findBanner(bannerId);

        ItemBanner item = findItem(
                bannerId,
                banner.getItems(),
                itemId
        );

        item.setActive(isActive);

        log.info(
                "Banner item {} status changed to {}",
                itemId,
                isActive
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void moveItem(
            UUID bannerId,
            UUID itemId,
            int newOrder
    ) {
        Banner banner = findBannerForUpdate(bannerId);

        List<ItemBanner> items = getOrderedItems(banner);

        ItemBanner item = findItem(
                bannerId,
                items,
                itemId
        );

        validateMoveOrder(newOrder, items.size());

        int currentOrder = items.indexOf(item) + 1;

        if (currentOrder == newOrder) {
            return;
        }

        items.remove(item);
        items.add(newOrder - 1, item);

        normalizeOrder(items);

        log.info(
                "Item {} moved in banner {} from {} to {}",
                itemId,
                bannerId,
                currentOrder,
                newOrder
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>Re-normalizes remaining item sort orders and schedules Cloudinary
     * deletion for the removed item's assets after commit.
     */
    @Override
    public void deleteItem(UUID bannerId, UUID itemId) {
        Banner banner = findBannerForUpdate(bannerId);

        List<ItemBanner> items = getOrderedItems(banner);

        ItemBanner item = findItem(
                bannerId,
                items,
                itemId
        );

        List<Asset> assets = assetsOf(item);

        banner.removeItem(item);
        normalizeOrder(items);

        deleteAssetsAfterCommit(assets);

        log.info(
                "Item {} deleted from banner {}",
                itemId,
                bannerId
        );
    }

    // =========================
    // HELPERS
    // =========================

    /**
     * Loads a banner by ID for read or non-locking mutation.
     *
     * @param bannerId the banner identifier
     * @return the matching banner
     * @throws BannerNotFoundException if no banner exists with {@code bannerId}
     */
    private Banner findBanner(UUID bannerId) {
        return bannerRepository.findById(bannerId)
                .orElseThrow(() ->
                        BannerNotFoundException.byId(bannerId)
                );
    }

    /**
     * Loads a banner by ID with a pessimistic write lock for structural or
     * ordering changes.
     *
     * @param bannerId the banner identifier
     * @return the locked banner
     * @throws BannerNotFoundException if no banner exists with {@code bannerId}
     */
    private Banner findBannerForUpdate(UUID bannerId) {
        return bannerRepository.findByIdForUpdate(bannerId)
                .orElseThrow(() ->
                        BannerNotFoundException.byId(bannerId)
                );
    }

    /**
     * Finds a banner item by ID within the given list.
     *
     * @param bannerId the owning banner identifier (used for error reporting)
     * @param items    candidate banner items
     * @param itemId   the target item identifier
     * @return the matching item
     * @throws BannerItemNotFoundException if the item is not in {@code items}
     */
    private ItemBanner findItem(
            UUID bannerId,
            List<ItemBanner> items,
            UUID itemId
    ) {
        return items.stream()
                .filter(candidate ->
                        Objects.equals(candidate.getId(), itemId)
                )
                .findFirst()
                .orElseThrow(() ->
                        BannerItemNotFoundException.of(bannerId, itemId)
                );
    }

    /**
     * Sorts and returns the banner's items in ascending {@code sortOrder}.
     *
     * @param banner the banner whose items should be ordered
     * @return the sorted item list
     */
    private List<ItemBanner> getOrderedItems(Banner banner) {
        List<ItemBanner> items = banner.getItems();

        items.sort(
                Comparator.comparingInt(ItemBanner::getSortOrder)
        );

        return items;
    }

    /**
     * Reassigns contiguous 1-based {@code sortOrder} values to the given items.
     *
     * @param items the items to normalize in their current list order
     */
    private void normalizeOrder(List<ItemBanner> items) {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setSortOrder(i + 1);
        }
    }

    /**
     * Ensures adding another item will not exceed {@link #MAX_ITEMS}.
     *
     * @param currentItems current number of items in the banner
     */
    private void validateItemLimit(int currentItems) {
        if (currentItems >= MAX_ITEMS) {
            throw ArtelierException.badRequest(
                    "A banner cannot have more than "
                            + MAX_ITEMS
                            + " items"
            );
        }
    }

    /**
     * Validates a 1-based target position when moving an existing item.
     *
     * @param order      requested 1-based position
     * @param totalItems total number of items in the banner
     */
    private void validateMoveOrder(int order, int totalItems) {
        if (order < 1 || order > totalItems) {
            throw BannerItemOrderOutOfRangeException.of(
                    order,
                    totalItems
            );
        }
    }

    /**
     * Validates a 1-based insertion position for a new item.
     *
     * @param order      requested 1-based position (1 through {@code totalItems + 1})
     * @param totalItems current number of items in the banner
     */
    private void validateInsertionOrder(int order, int totalItems) {
        if (order < 1 || order > totalItems + 1) {
            throw BannerItemOrderOutOfRangeException.of(
                    order,
                    totalItems + 1
            );
        }
    }

    /**
     * Returns all Cloudinary assets currently referenced by an item.
     *
     * @param item the banner item to inspect
     * @return list of referenced assets with their Cloudinary resource types
     */
    private List<Asset> assetsOf(ItemBanner item) {
        List<Asset> assets = new ArrayList<>();

        if (item.getBackgroundImageCloudinaryId() != null) {
            assets.add(new Asset(
                    item.getBackgroundImageCloudinaryId(),
                    CloudinaryService.RESOURCE_IMAGE
            ));
        }

        if (item.getModel3dPublicId() != null) {
            assets.add(new Asset(
                    item.getModel3dPublicId(),
                    CloudinaryService.RESOURCE_RAW
            ));
        }

        return assets;
    }

    /**
     * Deletes Cloudinary assets only after the database transaction commits.
     *
     * <p>Skips any asset whose public ID does not belong to {@link #BANNER_FOLDER_PREFIX}.
     *
     * @param assets candidate assets to remove
     */
    private void deleteAssetsAfterCommit(List<Asset> assets) {
        List<Asset> safe = assets.stream()
                .filter(asset ->
                        asset.publicId().startsWith(BANNER_FOLDER_PREFIX)
                )
                .toList();

        if (safe.isEmpty()) {
            return;
        }

        AfterCommitExecutor.run(() ->
                safe.forEach(asset ->
                        cloudinaryService.delete(
                                asset.publicId(),
                                asset.resourceType()
                        )
                )
        );
    }

    /**
     * Returns a copy of {@code response} containing only active banner items.
     *
     * @param response the source banner response
     * @return filtered banner response
     */
    private BannerResponse keepOnlyActiveItems(
            BannerResponse response
    ) {
        return new BannerResponse(
                response.id(),
                response.isActive(),
                response.createdAt(),
                response.items()
                        .stream()
                        .filter(ItemBannerResponse::isActive)
                        .toList()
        );
    }
}