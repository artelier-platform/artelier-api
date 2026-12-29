package com.artelier.api.banner.service.impl;

import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.entity.Banner;
import com.artelier.api.banner.entity.ItemBanner;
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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Default {@link BannerService} implementation.
 *
 * <p>Owns the banner domain rules: ordering of the items inside a banner,
 * activation flags for the banner and its items, and the reconciliation of
 * Cloudinary assets when items are updated or deleted.</p>
 *
 * <p><strong>Concurrency.</strong> Write operations that mutate the item
 * ordering take a pessimistic write lock on the banner row
 * ({@link BannerRepository#findByIdForUpdate(UUID)}) so two concurrent admins
 * cannot trample each other's {@code sortOrder} values.</p>
 *
 * <p><strong>Cloudinary lifecycle.</strong> Deletions of Cloudinary assets are
 * deferred until after the database transaction commits via
 * {@link AfterCommitExecutor}, so a rollback leaves the assets untouched. Only
 * assets whose {@code publicId} lives under the {@link #BANNER_FOLDER} prefix
 * are touched: the {@code publicId} arrives from the client and must not be
 * allowed to point at assets outside the banner folder (for example product
 * images).</p>
 *
 * <p>Lookup failures are reported through the banner-specific exceptions
 * ({@link BannerNotFoundException}, {@link BannerItemNotFoundException}) and
 * out-of-range ordering through {@link BannerItemOrderOutOfRangeException}, so
 * callers and the global exception handler can distinguish them without
 * parsing messages.</p>
 *
 * @see BannerService
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class BannerServiceImpl implements BannerService {

    private static final String BANNER_FOLDER = "artelier/banners";
    private static final String BANNER_FOLDER_PREFIX = BANNER_FOLDER + "/";

    private final BannerRepository bannerRepository;
    private final BannerMapper bannerMapper;
    private final ItemBannerMapper itemBannerMapper;
    private final CloudinaryService cloudinaryService;

    private static final int MAX_ITEMS = 20;

    /**
     * Value object pairing a Cloudinary {@code publicId} with its resource type
     * so the correct deletion API is called.
     */
    private record Asset(String publicId, String resourceType) {
    }

    // =========================
    // READ
    // =========================

    /**
     * {@inheritDoc}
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
     * {@inheritDoc}
     *
     * <p>Runs outside a transaction on purpose: while Cloudinary responds the
     * method must not hold a database connection from the pool.</p>
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public UploadedAssetResponse uploadImage(MultipartFile file) {
        ImageValidator.validate(file);

        CloudinaryUploadResponse uploaded = cloudinaryService.upload(file, BANNER_FOLDER);

        log.info("Banner image uploaded: {}", uploaded.getPublicId());

        return new UploadedAssetResponse(uploaded.getSecureUrl(), uploaded.getPublicId());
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

        log.info("Banner created successfully with id {}", savedBanner.getId());

        return bannerMapper.toResponse(savedBanner);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void updateBannerStatus(UUID bannerId, boolean isActive) {
        Banner banner = findBanner(bannerId);
        banner.setActive(isActive);

        log.info("Banner {} status changed to {}", bannerId, isActive);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Locks the banner row for update and schedules asset removal after the
     * transaction commits.</p>
     */
    @Override
    public void deleteBanner(UUID bannerId) {
        Banner banner = findBannerForUpdate(bannerId);

        List<Asset> assets = banner.getItems().stream()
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
     *
     * <p>Locks the banner row for update and flushes to assign the persisted
     * item identifier before mapping the response.</p>
     */
    @Override
    public ItemBannerResponse addItem(UUID bannerId, ItemBannerRequest request) {
        Banner banner = findBannerForUpdate(bannerId);
        List<ItemBanner> items = getOrderedItems(banner);

        validateItemLimit(items.size());
        ItemBanner item = itemBannerMapper.toEntity(request);
        item.setSortOrder(items.size() + 1);

        banner.addItem(item);
        bannerRepository.flush();

        log.info("Item {} added to banner {} at order {}",
                item.getId(), bannerId, item.getSortOrder());

        return itemBannerMapper.toResponse(item);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Locks the banner row for update, renumbers affected items into a
     * contiguous {@code 1..N} sequence, and flushes before returning.</p>
     */
    @Override
    public ItemBannerResponse addItem(UUID bannerId, ItemBannerRequest request, int order) {
        Banner banner = findBannerForUpdate(bannerId);
        List<ItemBanner> items = getOrderedItems(banner);

        validateItemLimit(items.size());
        validateInsertionOrder(order, items.size());

        ItemBanner item = itemBannerMapper.toEntity(request);

        items.add(order - 1, item);
        item.setBanner(banner);

        normalizeOrder(items);
        bannerRepository.flush();

        log.info("Item {} inserted in banner {} at order {}",
                item.getId(), bannerId, order);

        return itemBannerMapper.toResponse(item);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Compares referenced image and 3D model assets before and after the
     * update, scheduling only replaced assets for post-commit deletion.</p>
     */
    @Override
    public ItemBannerResponse updateItem(
            UUID bannerId,
            UUID itemId,
            ItemBannerUpdateRequest request
    ) {
        Banner banner = findBanner(bannerId);
        ItemBanner item = findItem(bannerId, banner.getItems(), itemId);

        List<Asset> before = assetsOf(item);

        itemBannerMapper.updateEntity(request, item);

        List<Asset> after = assetsOf(item);
        List<Asset> orphaned = before.stream()
                .filter(asset -> !after.contains(asset))
                .toList();
        deleteAssetsAfterCommit(orphaned);

        log.info("Item {} updated in banner {}", itemId, bannerId);

        return itemBannerMapper.toResponse(item);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void updateItemStatus(UUID bannerId, UUID itemId, boolean isActive) {
        Banner banner = findBanner(bannerId);
        ItemBanner item = findItem(bannerId, banner.getItems(), itemId);

        item.setActive(isActive);

        log.info("Banner item {} status changed to {}", itemId, isActive);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Locks the banner row for update and normalizes remaining positions.</p>
     */
    @Override
    public void moveItem(UUID bannerId, UUID itemId, int newOrder) {
        Banner banner = findBannerForUpdate(bannerId);
        List<ItemBanner> items = getOrderedItems(banner);

        ItemBanner item = findItem(bannerId, items, itemId);
        validateMoveOrder(newOrder, items.size());

        int currentOrder = items.indexOf(item) + 1;
        if (currentOrder == newOrder) {
            return;
        }

        items.remove(item);
        items.add(newOrder - 1, item);

        normalizeOrder(items);

        log.info("Item {} moved in banner {} from {} to {}",
                itemId, bannerId, currentOrder, newOrder);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Locks the banner row for update, normalizes remaining positions, and
     * schedules asset deletion after commit.</p>
     */
    @Override
    public void deleteItem(UUID bannerId, UUID itemId) {
        Banner banner = findBannerForUpdate(bannerId);
        List<ItemBanner> items = getOrderedItems(banner);

        ItemBanner item = findItem(bannerId, items, itemId);
        List<Asset> assets = assetsOf(item);

        banner.removeItem(item);
        normalizeOrder(items);

        deleteAssetsAfterCommit(assets);

        log.info("Item {} deleted from banner {}", itemId, bannerId);
    }

    // =========================
    // HELPERS
    // =========================

    /**
     * Loads the banner by id, throwing {@link BannerNotFoundException} when
     * missing.
     */
    private Banner findBanner(UUID bannerId) {
        return bannerRepository.findById(bannerId)
                .orElseThrow(() -> BannerNotFoundException.byId(bannerId));
    }

    /**
     * Loads the banner by id under a pessimistic write lock, throwing
     * {@link BannerNotFoundException} when missing.
     *
     * <p>Used by every operation that mutates the item ordering.</p>
     */
    private Banner findBannerForUpdate(UUID bannerId) {
        return bannerRepository.findByIdForUpdate(bannerId)
                .orElseThrow(() -> BannerNotFoundException.byId(bannerId));
    }

    /**
     * Looks up an item inside the given list, throwing
     * {@link BannerItemNotFoundException} when missing.
     */
    private ItemBanner findItem(UUID bannerId, List<ItemBanner> items, UUID itemId) {
        return items.stream()
                .filter(candidate -> Objects.equals(candidate.getId(), itemId))
                .findFirst()
                .orElseThrow(() -> BannerItemNotFoundException.of(bannerId, itemId));
    }

    /**
     * Returns the items sorted by {@code sortOrder} in ascending order.
     */
    private List<ItemBanner> getOrderedItems(Banner banner) {
        List<ItemBanner> items = banner.getItems();
        items.sort(Comparator.comparingInt(ItemBanner::getSortOrder));
        return items;
    }

    /**
     * Rewrites {@code sortOrder} on every item so the values form the sequence
     * {@code 1..N} in the given list order.
     */
    private void normalizeOrder(List<ItemBanner> items) {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setSortOrder(i + 1);
        }
    }

    private void validateItemLimit(int currentItems) {
        if (currentItems >= MAX_ITEMS) {
            throw ArtelierException.badRequest("A banner cannot have more than " + MAX_ITEMS + " items");
        }
    }

    /**
     * Validates that the requested move target is within {@code 1..totalItems}.
     *
     * @throws BannerItemOrderOutOfRangeException when the target is out of range
     */
    private void validateMoveOrder(int order, int totalItems) {
        if (order < 1 || order > totalItems) {
            throw BannerItemOrderOutOfRangeException.of(order, totalItems);
        }
    }

    /**
     * Validates that the requested insertion position is within
     * {@code 1..totalItems + 1}.
     *
     * @throws BannerItemOrderOutOfRangeException when the target is out of range
     */
    private void validateInsertionOrder(int order, int totalItems) {
        if (order < 1 || order > totalItems + 1) {
            throw BannerItemOrderOutOfRangeException.of(order, totalItems + 1);
        }
    }

    /**
     * Returns the Cloudinary assets currently referenced by the item.
     */
    private List<Asset> assetsOf(ItemBanner item) {
        List<Asset> assets = new ArrayList<>();
        if (item.getBackgroundImageCloudinaryId() != null) {
            assets.add(new Asset(
                    item.getBackgroundImageCloudinaryId(),
                    CloudinaryService.RESOURCE_IMAGE));
        }
        if (item.getModel3dPublicId() != null) {
            assets.add(new Asset(
                    item.getModel3dPublicId(),
                    CloudinaryService.RESOURCE_RAW));
        }
        return assets;
    }

    /**
     * Deletes the given Cloudinary assets after the surrounding transaction
     * commits successfully, so a rollback leaves the assets intact.
     *
     * <p>Only assets whose {@code publicId} lives under the
     * {@link #BANNER_FOLDER_PREFIX} prefix are touched: the {@code publicId}
     * arrives from the client and must not be allowed to point at assets
     * outside the banner folder.</p>
     */
    private void deleteAssetsAfterCommit(List<Asset> assets) {
        List<Asset> safe = assets.stream()
                .filter(asset -> asset.publicId().startsWith(BANNER_FOLDER_PREFIX))
                .toList();

        if (safe.isEmpty()) {
            return;
        }

        AfterCommitExecutor.run(() -> safe.forEach(asset ->
                cloudinaryService.delete(asset.publicId(), asset.resourceType())));
    }

    /**
     * Returns a copy of the response keeping only the active items.
     */
    private BannerResponse keepOnlyActiveItems(BannerResponse response) {
        return new BannerResponse(
                response.id(),
                response.isActive(),
                response.createdAt(),
                response.items().stream()
                        .filter(ItemBannerResponse::isActive)
                        .toList()
        );
    }
}