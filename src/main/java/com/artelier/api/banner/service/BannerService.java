package com.artelier.api.banner.service;

import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.enums.BannerAssetType;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for banner management.
 *
 * <p>The service covers three concerns:</p>
 * <ul>
 *   <li><strong>Read operations</strong> ({@link #getActiveBanners()},
 *       {@link #getAllBanners()}) for the public storefront and the admin
 *       back-office.</li>
 *   <li><strong>Asset uploads</strong> ({@link #uploadAsset(MultipartFile)})
 *       delegating to Cloudinary.</li>
 *   <li><strong>Banner and item mutations</strong> keeping the item ordering
 *       consistent, reconciling Cloudinary assets, and applying the
 *       {@code isActive} flags.</li>
 * </ul>
 *
 * <p>Lookup failures are reported through the banner-specific exceptions
 * ({@link com.artelier.api.banner.exception.BannerNotFoundException},
 * {@link com.artelier.api.banner.exception.BannerItemNotFoundException}) and
 * out-of-range ordering through
 * {@link com.artelier.api.banner.exception.BannerItemOrderOutOfRangeException}.</p>
 *
 * @see com.artelier.api.banner.service.impl.BannerServiceImpl
 */
public interface BannerService {

    /**
     * Returns the banners visible to the public storefront.
     *
     * <p>Only active banners are returned, and only their active items are
     * included. Banners whose items are all inactive are filtered out.</p>
     *
     * @return the list of active banners; never {@code null}, possibly empty
     */
    List<BannerResponse> getActiveBanners();

    /**
     * Returns every banner, regardless of its status. Intended for the admin
     * back-office.
     *
     * @return the list of banners, most recent first; never {@code null},
     *         possibly empty
     */
    List<BannerResponse> getAllBanners();

    /**
     * Uploads a banner asset (image or 3D model) to the banner folder in Cloudinary.
     *
     * @param file      the file to upload; must not be {@code null}
     * @param assetType the expected asset format controlling validation and upload handling
     * @return the uploaded asset metadata (URL and public id)
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 400 Bad Request} when the file is empty, too large,
     *         unsupported for {@code assetType}, or {@code assetType} is invalid
     */
    UploadedAssetResponse uploadAsset(
            MultipartFile file,
            BannerAssetType assetType
    );

    /**
     * Creates a new banner with its initial items.
     *
     * @param request the banner payload; must not be {@code null}
     * @return the created banner
     */
    BannerResponse createBanner(BannerRequest request);

    /**
     * Updates the {@code isActive} flag of a banner.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param isActive the new activation flag
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     */
    void updateBannerStatus(UUID bannerId, boolean isActive);

    /**
     * Deletes a banner and every item it contains. Cloudinary assets referenced
     * by the items are removed after the database transaction commits.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     */
    void deleteBanner(UUID bannerId);

    /**
     * Appends a new item to the end of the banner.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param request  the item payload; must not be {@code null}
     * @return the created item
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     */
    ItemBannerResponse addItem(UUID bannerId, ItemBannerRequest request);

    /**
     * Inserts a new item at the given position.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param request  the item payload; must not be {@code null}
     * @param order    the insertion position, between {@code 1} and
     *                 {@code totalItems + 1}
     * @return the created item
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     * @throws com.artelier.api.banner.exception.BannerItemOrderOutOfRangeException
     *         if the position is out of range
     */
    ItemBannerResponse addItem(UUID bannerId, ItemBannerRequest request, int order);

    /**
     * Updates the mutable fields of an existing item. Assets referenced by the
     * item that are no longer used after the update are scheduled for deletion
     * in Cloudinary.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param itemId   the item identifier; must not be {@code null}
     * @param request  the update payload; must not be {@code null}
     * @return the updated item
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     * @throws com.artelier.api.banner.exception.BannerItemNotFoundException if
     *         the item does not belong to the banner
     */
    ItemBannerResponse updateItem(UUID bannerId, UUID itemId, ItemBannerUpdateRequest request);

    /**
     * Updates the {@code isActive} flag of an item.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param itemId   the item identifier; must not be {@code null}
     * @param isActive the new activation flag
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     * @throws com.artelier.api.banner.exception.BannerItemNotFoundException if
     *         the item does not belong to the banner
     */
    void updateItemStatus(UUID bannerId, UUID itemId, boolean isActive);

    /**
     * Moves an existing item to the given position, renumbering the remaining
     * items so the sequence stays {@code 1..N}.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param itemId   the item identifier; must not be {@code null}
     * @param newOrder the new position, between {@code 1} and
     *                 {@code totalItems}
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     * @throws com.artelier.api.banner.exception.BannerItemNotFoundException if
     *         the item does not belong to the banner
     * @throws com.artelier.api.banner.exception.BannerItemOrderOutOfRangeException
     *         if the position is out of range
     */
    void moveItem(UUID bannerId, UUID itemId, int newOrder);

    /**
     * Deletes an item and renumbers the remaining ones. Cloudinary assets
     * referenced by the deleted item are removed after the transaction commits.
     *
     * @param bannerId the banner identifier; must not be {@code null}
     * @param itemId   the item identifier; must not be {@code null}
     * @throws com.artelier.api.banner.exception.BannerNotFoundException if the
     *         banner does not exist
     * @throws com.artelier.api.banner.exception.BannerItemNotFoundException if
     *         the item does not belong to the banner
     */
    void deleteItem(UUID bannerId, UUID itemId);
}