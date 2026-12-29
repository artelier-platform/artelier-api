package com.artelier.api.banner.controller;

import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.request.PositionRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.enums.BannerAssetType;
import com.artelier.api.banner.service.BannerService;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.swagger.SwaggerExamples;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/banners")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
        name = "Banners",
        description = """
                Banner lifecycle for the storefront.
                ## Access
                | Endpoint | Access |
                |----------|--------|
                | `GET /banners` | **Public** — active banners only |
                | Every other endpoint | **Admin only** (Bearer + `ADMIN`) |
                ## Item ordering
                Items are numbered `1..N`. Inserting, moving or deleting renumbers
                the rest so the sequence stays contiguous.
                ## Cloudinary assets
                Upload via `POST /banners/upload` before referencing. Replacing or
                deleting an item removes unused assets after the DB commit.
                """
)
public class BannerController {

    private final BannerService bannerService;

    @GetMapping
    @SecurityRequirements
    @Operation(
            operationId = "getActiveBanners",
            summary = "List active banners",
            description = """
                    Public. Returns active banners with only their active items;
                    banners whose items are all inactive are filtered out. Empty
                    `data` when none.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Active banners retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.BannerListResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_LIST_ACTIVE)))
    public ResponseEntity<AppResponse<List<BannerResponse>>> getActiveBanners() {
        return ResponseEntity.ok(AppResponse.success(
                "Banners retrieved", bannerService.getActiveBanners()));
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "getAllBanners", summary = "List every banner (admin)",
            description = "Every banner, most recent first, including inactive ones.")
    @ApiResponse(responseCode = "200", description = "Banners retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.BannerListResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_LIST)))
    public ResponseEntity<AppResponse<List<BannerResponse>>> getAllBanners() {
        return ResponseEntity.ok(AppResponse.success(
                "Banners retrieved", bannerService.getAllBanners()));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "createBanner", summary = "Create banner (admin)",
            description = """
                    Creates a banner with 1–20 items. Each item needs at least one
                    background source (`backgroundImageUrl` or `model3dUrl`). When
                    `showTitle`/`showDescription`/`showButton` are enabled, the
                    corresponding fields become required.
                    """)
    @ApiResponse(responseCode = "201", description = "Banner created",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.BannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_CREATED)))
    public ResponseEntity<AppResponse<BannerResponse>> createBanner(
            @Valid @RequestBody BannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Banner created", bannerService.createBanner(request)));
    }

    @PatchMapping("/{bannerId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "updateBannerStatus", summary = "Update banner status (admin)",
            description = "Activates or deactivates a banner.")
    @ApiResponse(responseCode = "204", description = "Status updated")
    public ResponseEntity<Void> updateBannerStatus(
            @PathVariable UUID bannerId,
            @RequestParam boolean isActive
    ) {
        bannerService.updateBannerStatus(bannerId, isActive);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{bannerId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "deleteBanner", summary = "Delete banner (admin)",
            description = """
                    Deletes the banner and its items. Cloudinary assets are removed
                    after the DB transaction commits.
                    """)
    @ApiResponse(responseCode = "204", description = "Banner deleted")
    public ResponseEntity<Void> deleteBanner(@PathVariable UUID bannerId) {
        bannerService.deleteBanner(bannerId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{bannerId}/items")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "addItem", summary = "Append item (admin)",
            description = "Appends a new item at the end of the banner.")
    @ApiResponse(responseCode = "201", description = "Item created",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ItemBannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_ITEM_CREATED)))
    public ResponseEntity<AppResponse<ItemBannerResponse>> addItem(
            @PathVariable UUID bannerId,
            @Valid @RequestBody ItemBannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Item created",
                        bannerService.addItem(bannerId, request)));
    }

    @PostMapping("/{bannerId}/items/position")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "addItemAtPosition", summary = "Insert item at position (admin)",
            description = """
                    Inserts at `order` (1..totalItems+1). Remaining items are renumbered
                    so the sequence stays `1..N`.
                    """)
    @ApiResponse(responseCode = "201", description = "Item created",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ItemBannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_ITEM_CREATED)))
    public ResponseEntity<AppResponse<ItemBannerResponse>> addItemAtPosition(
            @PathVariable UUID bannerId,
            @RequestParam int order,
            @Valid @RequestBody ItemBannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Item created",
                        bannerService.addItem(bannerId, request, order)));
    }

    @PutMapping("/{bannerId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "updateItem", summary = "Update item (admin)",
            description = """
                    Updates mutable fields. Unused Cloudinary assets are removed after
                    the DB commit.
                    """)
    @ApiResponse(responseCode = "200", description = "Item updated",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ItemBannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_ITEM_UPDATED)))
    @ApiResponse(responseCode = "404", description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = SwaggerExamples.BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = SwaggerExamples.BANNER_ITEM_NOT_FOUND)
                    }))
    public ResponseEntity<AppResponse<ItemBannerResponse>> updateItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody ItemBannerUpdateRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success("Item updated",
                bannerService.updateItem(bannerId, itemId, request)));
    }

    @PatchMapping("/{bannerId}/items/{itemId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "updateItemStatus", summary = "Update item status (admin)",
            description = "Activates or deactivates a banner item.")
    @ApiResponse(responseCode = "204", description = "Status updated")
    @ApiResponse(responseCode = "404", description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = SwaggerExamples.BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = SwaggerExamples.BANNER_ITEM_NOT_FOUND)
                    }))
    public ResponseEntity<Void> updateItemStatus(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @RequestParam boolean isActive
    ) {
        bannerService.updateItemStatus(bannerId, itemId, isActive);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{bannerId}/items/{itemId}/position")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "moveItem", summary = "Move item (admin)",
            description = """
                    Moves the item to `newOrder` (1..totalItems). Remaining items are
                    renumbered so the sequence stays `1..N`.
                    """)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = PositionRequest.class),
                    examples = @ExampleObject(value = SwaggerExamples.POSITION_MOVE)))
    @ApiResponse(responseCode = "204", description = "Item moved")
    @ApiResponse(responseCode = "404", description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = SwaggerExamples.BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = SwaggerExamples.BANNER_ITEM_NOT_FOUND)
                    }))
    public ResponseEntity<Void> moveItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody PositionRequest request
    ) {
        bannerService.moveItem(bannerId, itemId, request.newOrder());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{bannerId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "deleteItem", summary = "Delete item (admin)",
            description = """
                    Deletes the item and renumbers the rest. Cloudinary assets are
                    removed after the DB commit.
                    """)
    @ApiResponse(responseCode = "204", description = "Item deleted")
    @ApiResponse(responseCode = "404", description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = SwaggerExamples.BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = SwaggerExamples.BANNER_ITEM_NOT_FOUND)
                    }))
    public ResponseEntity<Void> deleteItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId
    ) {
        bannerService.deleteItem(bannerId, itemId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "uploadBannerAsset", summary = "Upload banner asset (admin)",
            description = "Uploads an image or GLB model to Cloudinary. Part names: `file`, `assetType` (IMAGE or MODEL_3D).")
    @ApiResponse(responseCode = "200", description = "Asset uploaded",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UploadedAssetResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_UPLOADED)))
    public ResponseEntity<AppResponse<UploadedAssetResponse>> uploadAsset(
            @RequestPart("file") MultipartFile file,
            @RequestParam("assetType") BannerAssetType assetType
    ) {
        return ResponseEntity.ok(
                AppResponse.success(
                        "Asset uploaded",
                        bannerService.uploadAsset(file, assetType)
                )
        );
    }
}