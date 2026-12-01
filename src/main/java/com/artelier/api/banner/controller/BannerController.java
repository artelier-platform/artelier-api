package com.artelier.api.banner.controller;

import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.request.PositionRequest;
import com.artelier.api.banner.service.BannerService;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.shared.dto.AppResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * REST controller exposing the banner lifecycle.
 *
 * <h2>Access model</h2>
 * <ul>
 *   <li><b>Public</b>: {@code GET /banners} — the storefront reads the active
 *       banners. It is explicitly excluded from the global {@code bearerAuth}
 *       requirement through {@link SecurityRequirements}.</li>
 *   <li><b>Admin</b>: every other endpoint mutates banners or items and is
 *       guarded by {@code @PreAuthorize("hasRole('ADMIN')")}.</li>
 * </ul>
 *
 * <h2>Response conventions</h2>
 * <ul>
 *   <li>Every JSON response is wrapped in {@link AppResponse}
 *       ({@code success}, {@code message}, optional {@code data}).</li>
 *   <li>Errors are translated to {@link AppResponse} with
 *       {@code success = false} by the global exception handler.</li>
 * </ul>
 *
 * <p>This class only handles HTTP concerns (routing, validation, status codes
 * and documentation). Ordering, asset reconciliation, ownership and cache
 * behavior live in {@link BannerService}.</p>
 *
 * @see BannerService
 */
@RestController
@RequestMapping("/banners")
@RequiredArgsConstructor
@Tag(
        name = "Banners",
        description = """
        Banner lifecycle management for the storefront.

        ## Access

        | Endpoint | Access |
        |----------|--------|
        | `GET /banners` | **Public** — active banners only |
        | Every other endpoint | **Admin only** (Bearer token with `ADMIN` role) |

        ## Item Ordering

        Items inside a banner are always numbered `1..N`. Inserting, moving or
        deleting an item renumbers the remaining ones so the sequence stays
        contiguous.

        ## Cloudinary Assets

        Images and 3D models are uploaded through `POST /banners/upload` before
        being referenced by an item. Replacing or deleting an item automatically
        removes the assets it no longer uses, but only after the database
        transaction commits.
        """
)
public class BannerController {

    // =========================================================
    // OpenAPI shared descriptions
    // =========================================================

    private static final String DESC_UNAUTHORIZED = "Not authenticated";
    private static final String DESC_FORBIDDEN = "Caller is not an admin";
    private static final String DESC_SERVER_ERROR = "Unexpected server error";
    private static final String DESC_BANNER_NOT_FOUND = "Banner not found";
    private static final String DESC_ITEM_NOT_FOUND = "Banner item not found";

    // =========================================================
    // OpenAPI shared examples
    // =========================================================

    private static final String EXAMPLE_UNAUTHORIZED = """
            {
              "success": false,
              "message": "Unauthorized"
            }
            """;

    private static final String EXAMPLE_BANNER_NOT_FOUND = """
            {
              "success": false,
              "message": "Banner not found: <uuid>"
            }
            """;

    private static final String EXAMPLE_ITEM_NOT_FOUND = """
            {
              "success": false,
              "message": "Banner item not found: <uuid> in banner <uuid>"
            }
            """;

    // =========================================================
    // Dependencies
    // =========================================================

    private final BannerService bannerService;

    // =========================================================
    // PUBLIC
    // =========================================================

    /**
     * Retrieves the banners that are currently active.
     *
     * <p>Only active items are included in each banner; banners whose items are
     * all inactive are filtered out of the result.</p>
     *
     * @return {@code 200} with the list of active banners; empty when there are none
     */
    @GetMapping
    @SecurityRequirements
    @Operation(
            operationId = "getActiveBanners",
            summary = "List active banners",
            description = """
            Retrieves the banners that are currently active.

            ## Access

            This endpoint is public and does not require authentication.

            ## Result

            - Only active banners are returned.
            - Only active items are included in each banner.
            - Banners whose items are all inactive are filtered out.
            - When there are no active banners, the endpoint still responds
              with `200` and an empty `data` list.
            """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Active banners retrieved successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "banners-empty",
                            summary = "No active banners",
                            value = """
                                    {
                                      "success": true,
                                      "message": "Banners retrieved",
                                      "data": []
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<List<BannerResponse>>> getActiveBanners() {
        return ResponseEntity.ok(AppResponse.success(
                "Banners retrieved",
                bannerService.getActiveBanners()
        ));
    }

    // =========================================================
    // ADMIN — banners
    // =========================================================

    /**
     * Retrieves every banner, regardless of its status. Intended for the admin
     * back-office.
     *
     * @return {@code 200} with every banner, most recent first
     */
    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "getAllBanners",
            summary = "List every banner (admin)",
            description = "Returns every banner, most recent first, including inactive ones."
    )
    @ApiResponse(responseCode = "200", description = "Banners retrieved")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<List<BannerResponse>>> getAllBanners() {
        return ResponseEntity.ok(AppResponse.success(
                "Banners retrieved",
                bannerService.getAllBanners()
        ));
    }

    /**
     * Creates a new banner with its initial items.
     *
     * @param request the banner payload
     * @return {@code 201} with the created banner
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "createBanner",
            summary = "Create banner (admin)",
            description = """
            Creates a banner with its initial items.

            ## Validation

            - Between 1 and 20 items are required.
            - Each item must supply at least one background source
              (`backgroundImageUrl` or `model3dUrl`).
            - When `showTitle`, `showDescription` or `showButton` are enabled,
              the corresponding fields become required.
            """
    )
    @ApiResponse(responseCode = "201", description = "Banner created")
    @ApiResponse(responseCode = "400", description = "Invalid payload")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<BannerResponse>> createBanner(
            @Valid @RequestBody BannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Banner created", bannerService.createBanner(request)));
    }

    /**
     * Activates or deactivates a banner.
     *
     * @param bannerId the banner identifier
     * @param isActive the new activation flag
     * @return {@code 204} with no body
     */
    @PatchMapping("/{bannerId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "updateBannerStatus",
            summary = "Update banner status (admin)",
            description = "Activates or deactivates a banner."
    )
    @ApiResponse(responseCode = "204", description = "Status updated")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = DESC_BANNER_NOT_FOUND,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "not-found", value = EXAMPLE_BANNER_NOT_FOUND)
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<Void> updateBannerStatus(
            @Parameter(description = "Banner UUID", required = true)
            @PathVariable UUID bannerId,
            @Parameter(description = "New activation flag", required = true)
            @RequestParam boolean isActive
    ) {
        bannerService.updateBannerStatus(bannerId, isActive);
        return ResponseEntity.noContent().build();
    }

    /**
     * Deletes a banner and every item it contains.
     *
     * @param bannerId the banner identifier
     * @return {@code 204} with no body
     */
    @DeleteMapping("/{bannerId}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "deleteBanner",
            summary = "Delete banner (admin)",
            description = """
            Deletes a banner and every item it contains.

            ## Cloudinary Cleanup

            Assets referenced by the deleted items are removed from Cloudinary
            after the database transaction commits, so a rollback leaves the
            assets intact.
            """
    )
    @ApiResponse(responseCode = "204", description = "Banner deleted")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = DESC_BANNER_NOT_FOUND,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "not-found", value = EXAMPLE_BANNER_NOT_FOUND)
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<Void> deleteBanner(
            @Parameter(description = "Banner UUID", required = true)
            @PathVariable UUID bannerId
    ) {
        bannerService.deleteBanner(bannerId);
        return ResponseEntity.noContent().build();
    }

    // =========================================================
    // ADMIN — items
    // =========================================================

    /**
     * Appends a new item to the end of the banner.
     *
     * @param bannerId the banner identifier
     * @param request  the item payload
     * @return {@code 201} with the created item
     */
    @PostMapping("/{bannerId}/items")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "addItem",
            summary = "Append item (admin)",
            description = "Appends a new item to the end of the banner."
    )
    @ApiResponse(responseCode = "201", description = "Item created")
    @ApiResponse(responseCode = "400", description = "Invalid payload")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = DESC_BANNER_NOT_FOUND,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "not-found", value = EXAMPLE_BANNER_NOT_FOUND)
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<ItemBannerResponse>> addItem(
            @PathVariable UUID bannerId,
            @Valid @RequestBody ItemBannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Item created",
                        bannerService.addItem(bannerId, request)));
    }

    /**
     * Inserts a new item at the given position.
     *
     * @param bannerId the banner identifier
     * @param request  the item payload
     * @param order    the insertion position, between {@code 1} and {@code totalItems + 1}
     * @return {@code 201} with the created item
     */
    @PostMapping("/{bannerId}/items/position")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "addItemAtPosition",
            summary = "Insert item at position (admin)",
            description = """
            Inserts a new item at the given position.

            The remaining items are renumbered so the sequence stays `1..N`.
            The position must be between `1` and `totalItems + 1`.
            """
    )
    @ApiResponse(responseCode = "201", description = "Item created")
    @ApiResponse(responseCode = "400", description = "Invalid payload or position out of range")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = DESC_BANNER_NOT_FOUND,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "not-found", value = EXAMPLE_BANNER_NOT_FOUND)
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<ItemBannerResponse>> addItemAtPosition(
            @PathVariable UUID bannerId,
            @RequestParam int order,
            @Valid @RequestBody ItemBannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Item created",
                        bannerService.addItem(bannerId, request, order)));
    }

    /**
     * Updates the mutable fields of an existing item.
     *
     * @param bannerId the banner identifier
     * @param itemId   the item identifier
     * @param request  the update payload
     * @return {@code 200} with the updated item
     */
    @PutMapping("/{bannerId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "updateItem",
            summary = "Update item (admin)",
            description = """
            Updates the mutable fields of an existing item.

            ## Cloudinary Cleanup

            Assets referenced by the item that are no longer used after the
            update are removed from Cloudinary after the transaction commits.
            """
    )
    @ApiResponse(responseCode = "200", description = "Item updated")
    @ApiResponse(responseCode = "400", description = "Invalid payload")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = EXAMPLE_BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = EXAMPLE_ITEM_NOT_FOUND)
                    }
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<ItemBannerResponse>> updateItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody ItemBannerUpdateRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success("Item updated",
                bannerService.updateItem(bannerId, itemId, request)));
    }

    /**
     * Activates or deactivates a banner item.
     *
     * @param bannerId the banner identifier
     * @param itemId   the item identifier
     * @param isActive the new activation flag
     * @return {@code 204} with no body
     */
    @PatchMapping("/{bannerId}/items/{itemId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "updateItemStatus",
            summary = "Update item status (admin)",
            description = "Activates or deactivates a banner item."
    )
    @ApiResponse(responseCode = "204", description = "Status updated")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = EXAMPLE_BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = EXAMPLE_ITEM_NOT_FOUND)
                    }
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<Void> updateItemStatus(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @RequestParam boolean isActive
    ) {
        bannerService.updateItemStatus(bannerId, itemId, isActive);
        return ResponseEntity.noContent().build();
    }

    /**
     * Moves an existing item to the given position.
     *
     * @param bannerId the banner identifier
     * @param itemId   the item identifier
     * @param request  the new position payload
     * @return {@code 204} with no body
     */
    @PatchMapping("/{bannerId}/items/{itemId}/position")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "moveItem",
            summary = "Move item (admin)",
            description = """
            Moves an existing item to the given position.

            The remaining items are renumbered so the sequence stays `1..N`.
            The target position must be between `1` and `totalItems`.
            """
    )
    @ApiResponse(responseCode = "204", description = "Item moved")
    @ApiResponse(responseCode = "400", description = "Position out of range")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = EXAMPLE_BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = EXAMPLE_ITEM_NOT_FOUND)
                    }
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<Void> moveItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody PositionRequest request
    ) {
        bannerService.moveItem(bannerId, itemId, request.newOrder());
        return ResponseEntity.noContent().build();
    }

    /**
     * Deletes a banner item and renumbers the remaining ones.
     *
     * @param bannerId the banner identifier
     * @param itemId   the item identifier
     * @return {@code 204} with no body
     */
    @DeleteMapping("/{bannerId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "deleteItem",
            summary = "Delete item (admin)",
            description = """
            Deletes a banner item and renumbers the remaining ones.

            ## Cloudinary Cleanup

            Assets referenced by the deleted item are removed from Cloudinary
            after the transaction commits.
            """
    )
    @ApiResponse(responseCode = "204", description = "Item deleted")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(
            responseCode = "404",
            description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = EXAMPLE_BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = EXAMPLE_ITEM_NOT_FOUND)
                    }
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<Void> deleteItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId
    ) {
        bannerService.deleteItem(bannerId, itemId);
        return ResponseEntity.noContent().build();
    }

    // =========================================================
    // ADMIN — upload
    // =========================================================

    /**
     * Uploads an image to the banner folder in Cloudinary.
     *
     * @param file the multipart file to upload
     * @return {@code 200} with the uploaded asset metadata
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "uploadBannerImage",
            summary = "Upload banner image (admin)",
            description = """
            Uploads an image to the banner folder in Cloudinary.

            ## Accepted Formats

            JPG, PNG, WEBP or GIF, up to 5 MB.

            ## Next Step

            Use the returned `publicId` and `url` as the
            `backgroundImageCloudinaryId` and `backgroundImageUrl` of a banner
            item.
            """
    )
    @ApiResponse(responseCode = "200", description = "Asset uploaded")
    @ApiResponse(responseCode = "400", description = "Invalid file")
    @ApiResponse(responseCode = "401", description = DESC_UNAUTHORIZED)
    @ApiResponse(responseCode = "403", description = DESC_FORBIDDEN)
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<UploadedAssetResponse>> uploadImage(
            @RequestPart("file") MultipartFile file
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Asset uploaded",
                bannerService.uploadImage(file)
        ));
    }
}