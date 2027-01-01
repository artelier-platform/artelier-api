package com.artelier.api.admin.controller;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import com.artelier.api.order.service.OrderService;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.dto.response.AdminOrderResponse;
import com.artelier.api.order.dto.request.ShipOrderRequest;
import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.request.PositionRequest;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.banner.enums.BannerAssetType;
import com.artelier.api.banner.service.BannerService;
import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.catalog.service.CategoryService;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.customorder.dto.request.CustomOrderStatusRequest;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.service.CustomOrderService;
import com.artelier.api.order.dto.request.StatusRequest;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.swagger.SwaggerExamples;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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
 * Administrative REST controller for managing users, banners, banner items,
 * categories, catalog products and custom orders. All endpoints require {@code ADMIN} role.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin", description = "Administrative API: users, banners, banner items, categories, products and custom orders.")
public class AdminController {

    private static final String TAG_USERS = "Admin - Users";
    private static final String TAG_BANNERS = "Admin - Banners";
    private static final String TAG_BANNER_ITEMS = "Admin - Banner items";
    private static final String TAG_CATEGORIES = "Admin - Categories";
    private static final String TAG_PRODUCTS = "Admin - Products";
    private static final String TAG_CUSTOM_ORDERS = "Admin - Custom orders";
    private static final String TAG_ORDERS = "Admin - Orders";

    private final BannerService bannerService;
    private final UserService userService;
    private final CategoryService categoryService;
    private final ProductService productService;
    private final CustomOrderService customOrderService;
    private final OrderService orderService;

    // -------------------------------------------------------------------------
    // Users
    // -------------------------------------------------------------------------

    /** Bans a user account (idempotent). */
    @PatchMapping("/users/{id}/ban")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_USERS)
    @Operation(operationId = "banUser", summary = "Ban a user",
            description = "Marks the user as banned. Idempotent.")
    @ApiResponse(responseCode = "200", description = "User banned successfully",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_BANNED)))
    public ResponseEntity<AppResponse<Void>> banUser(@PathVariable UUID id) {
        userService.suspend(id);
        return ResponseEntity.ok(AppResponse.success("User banned"));
    }

    /** Removes a ban from a user account (idempotent). */
    @PatchMapping("/users/{id}/unban")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_USERS)
    @Operation(operationId = "unbanUser", summary = "Unban a user",
            description = "Removes the ban. Idempotent.")
    @ApiResponse(responseCode = "200", description = "User unbanned successfully",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_UNBANNED)))
    public ResponseEntity<AppResponse<Void>> unbanUser(@PathVariable UUID id) {
        userService.activate(id);
        return ResponseEntity.ok(AppResponse.success("User unbanned"));
    }

    /** Returns a paginated list of users, optionally searched and filtered. */
    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_USERS)
    @Operation(operationId = "listUsers", summary = "List users",
            description = "Paginated users, newest first. `search` matches username, full name or email; "
                    + "`role` and `status` filter. Page starts at 0; size 1–100.")
    @ApiResponse(responseCode = "200", description = "Users retrieved",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UserProfilePageResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.USER_PAGE)))
    @ApiResponse(responseCode = "400", description = "Invalid pagination parameters",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "Negative page", value = SwaggerExamples.PAGINATION_NEGATIVE_PAGE),
                            @ExampleObject(name = "Invalid page size", value = SwaggerExamples.PAGINATION_INVALID_SIZE)
                    }))
    public ResponseEntity<AppResponse<Page<UserProfileResponse>>> listUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @Parameter(in = ParameterIn.QUERY,
                    schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") int page,
            @Parameter(in = ParameterIn.QUERY,
                    schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(AppResponse.success("Users retrieved", userService.listUsers(search, role, status, page, size)));
    }

    // -------------------------------------------------------------------------
    // Banners
    // -------------------------------------------------------------------------

    /** Lists all banners, including inactive ones and their items. */
    @GetMapping("/banners")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNERS)
    @Operation(operationId = "getAllBanners", summary = "List all banners",
            description = "All banners including inactive and their items.")
    @ApiResponse(responseCode = "200", description = "Banners retrieved",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.BannerListResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_LIST)))
    public ResponseEntity<AppResponse<List<BannerResponse>>> getAllBanners() {
        return ResponseEntity.ok(AppResponse.success("Banners retrieved", bannerService.getAllBanners()));
    }

    /** Uploads an image or 3D model asset for a banner to Cloudinary. */
    @PostMapping(value = "/banners/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNERS)
    @Operation(operationId = "uploadBannerAsset", summary = "Upload a banner asset",
            description = "Uploads an image or GLB model to Cloudinary. Part names: `file`, `assetType` (IMAGE or MODEL_3D).")
    @ApiResponse(responseCode = "201", description = "Asset uploaded",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.UploadedAssetResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_UPLOADED)))
    @ApiResponse(responseCode = "400", description = "Invalid asset file",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "Empty file", value = SwaggerExamples.UPLOAD_EMPTY_FILE),
                            @ExampleObject(name = "File too large", value = SwaggerExamples.UPLOAD_TOO_LARGE),
                            @ExampleObject(name = "Invalid media type", value = SwaggerExamples.UPLOAD_INVALID_MEDIA_TYPE)
                    }))
    public ResponseEntity<AppResponse<UploadedAssetResponse>> uploadBannerAsset(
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

    /** Creates a new banner with 1–20 items. */
    @PostMapping("/banners")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNERS)
    @Operation(operationId = "createBanner", summary = "Create a banner",
            description = "Creates a banner with 1–20 items. Upload images first via `/admin/banners/uploads`.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = BannerRequest.class)))
    @ApiResponse(responseCode = "201", description = "Banner created",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.BannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_CREATED)))
    @ApiResponse(responseCode = "400", description = "Validation failed",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.VALIDATION_FAILED)))
    public ResponseEntity<AppResponse<BannerResponse>> createBanner(@Valid @RequestBody BannerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Banner created", bannerService.createBanner(request)));
    }

    /** Activates or deactivates a banner. */
    @PatchMapping("/banners/{bannerId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNERS)
    @Operation(operationId = "updateBannerStatus", summary = "Update banner status",
            description = "Activates or deactivates a banner. Inactive banners are hidden from the storefront.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = StatusRequest.class),
                    examples = {
                            @ExampleObject(name = "activate", value = SwaggerExamples.STATUS_ACTIVATE),
                            @ExampleObject(name = "deactivate", value = SwaggerExamples.STATUS_DEACTIVATE)
                    }))
    @ApiResponse(responseCode = "204", description = "Status updated")
    @ApiResponse(responseCode = "404", description = "Banner not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_NOT_FOUND)))
    public ResponseEntity<Void> updateBannerStatus(
            @PathVariable UUID bannerId,
            @Valid @RequestBody StatusRequest request
    ) {
        bannerService.updateBannerStatus(bannerId, request.isActive());
        return ResponseEntity.noContent().build();
    }

    /** Permanently deletes a banner and its items; assets are removed after commit. */
    @DeleteMapping("/banners/{bannerId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNERS)
    @Operation(operationId = "deleteBanner", summary = "Delete a banner",
            description = "Deletes the banner and its items. Cloudinary assets are deleted after commit. Irreversible.")
    @ApiResponse(responseCode = "204", description = "Banner deleted")
    public ResponseEntity<Void> deleteBanner(@PathVariable UUID bannerId) {
        bannerService.deleteBanner(bannerId);
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------------------
    // Banner items
    // -------------------------------------------------------------------------

    /** Appends a new item to the end of a banner. */
    @PostMapping("/banners/{bannerId}/items")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNER_ITEMS)
    @Operation(operationId = "addBannerItem", summary = "Add an item to a banner",
            description = "Appends at the end. Use `/items/{order}` to insert at a position.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ItemBannerRequest.class)))
    @ApiResponse(responseCode = "201", description = "Item added",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ItemBannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_ITEM)))
    public ResponseEntity<AppResponse<ItemBannerResponse>> addBannerItem(
            @PathVariable UUID bannerId,
            @Valid @RequestBody ItemBannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Item added", bannerService.addItem(bannerId, request)));
    }

    /** Inserts a new item at a 1-based position within a banner. */
    @PostMapping("/banners/{bannerId}/items/{order}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNER_ITEMS)
    @Operation(operationId = "insertBannerItem", summary = "Insert an item at a position",
            description = "One-based position, 1..count+1. Max 20 items per banner.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ItemBannerRequest.class)))
    @ApiResponse(responseCode = "201", description = "Item inserted",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ItemBannerResponseBody.class)))
    @ApiResponse(responseCode = "400", description = "Invalid insertion position",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.INSERTION_ORDER_OUT_OF_RANGE)))
    public ResponseEntity<AppResponse<ItemBannerResponse>> insertBannerItem(
            @PathVariable UUID bannerId,
            @Parameter(in = ParameterIn.PATH, schema = @Schema(type = "integer", minimum = "1"))
            @PathVariable int order,
            @Valid @RequestBody ItemBannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Item added", bannerService.addItem(bannerId, request, order)));
    }

    /** Updates content and visibility of an existing banner item. */
    @PutMapping("/banners/{bannerId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNER_ITEMS)
    @Operation(operationId = "updateBannerItem", summary = "Update a banner item",
            description = "Content and visibility only; position and status use their own endpoints.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ItemBannerUpdateRequest.class)))
    @ApiResponse(responseCode = "200", description = "Item updated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ItemBannerResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.BANNER_ITEM_UPDATED)))
    public ResponseEntity<AppResponse<ItemBannerResponse>> updateBannerItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody ItemBannerUpdateRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success("Item updated",
                bannerService.updateItem(bannerId, itemId, request)));
    }

    /** Activates or deactivates a banner item without changing its position. */
    @PatchMapping("/banners/{bannerId}/items/{itemId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNER_ITEMS)
    @Operation(operationId = "updateBannerItemStatus", summary = "Update item status",
            description = "Activates or deactivates an item. Inactive items keep their position.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = StatusRequest.class),
                    examples = {
                            @ExampleObject(name = "activate", value = SwaggerExamples.STATUS_ACTIVATE),
                            @ExampleObject(name = "deactivate", value = SwaggerExamples.STATUS_DEACTIVATE)
                    }))
    @ApiResponse(responseCode = "204", description = "Status updated")
    @ApiResponse(responseCode = "404", description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = SwaggerExamples.BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = SwaggerExamples.BANNER_ITEM_NOT_FOUND)
                    }))
    public ResponseEntity<Void> updateBannerItemStatus(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody StatusRequest request
    ) {
        bannerService.updateItemStatus(bannerId, itemId, request.isActive());
        return ResponseEntity.noContent().build();
    }

    /** Moves a banner item to a new 1-based position and reorders siblings. */
    @PatchMapping("/banners/{bannerId}/items/{itemId}/position")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNER_ITEMS)
    @Operation(operationId = "moveBannerItem", summary = "Move a banner item",
            description = "One-based new position, 1..total items. Other items are reordered.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = PositionRequest.class),
                    examples = @ExampleObject(value = SwaggerExamples.POSITION_MOVE)))
    @ApiResponse(responseCode = "204", description = "Position updated")
    @ApiResponse(responseCode = "400", description = "Invalid position",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.INSERTION_ORDER_OUT_OF_RANGE)))
    @ApiResponse(responseCode = "404", description = "Banner or item not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = {
                            @ExampleObject(name = "banner-not-found", value = SwaggerExamples.BANNER_NOT_FOUND),
                            @ExampleObject(name = "item-not-found", value = SwaggerExamples.BANNER_ITEM_NOT_FOUND)
                    }))
    public ResponseEntity<Void> moveBannerItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId,
            @Valid @RequestBody PositionRequest request
    ) {
        bannerService.moveItem(bannerId, itemId, request.newOrder());
        return ResponseEntity.noContent().build();
    }

    /** Deletes a banner item and normalizes remaining positions. */
    @DeleteMapping("/banners/{bannerId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_BANNER_ITEMS)
    @Operation(operationId = "deleteBannerItem", summary = "Delete a banner item",
            description = "Removes the item and normalizes positions. Assets deleted after commit. Irreversible.")
    @ApiResponse(responseCode = "204", description = "Item deleted")
    public ResponseEntity<Void> deleteBannerItem(
            @PathVariable UUID bannerId,
            @PathVariable UUID itemId
    ) {
        bannerService.deleteItem(bannerId, itemId);
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------------------
    // Products
    // -------------------------------------------------------------------------

    /** Lists products, including inactive ones, with optional search and filters. */
    @GetMapping("/products")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_PRODUCTS)
    @Operation(operationId = "listAdminProducts", summary = "List products for administration",
            description = """
                    Paginated products, active and inactive. `search` matches name or slug;
                    `categoryId` and `active` filter. Sortable by `name`, `price` or
                    `createdAt` (newest first by default); size up to 100.
                    """)
    @ApiResponse(responseCode = "200", description = "Products retrieved",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductPageResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PRODUCT_PAGE)))
    @ApiResponse(responseCode = "400", description = "Invalid query parameter")
    public ResponseEntity<AppResponse<Page<ProductResponse>>> listProducts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) Boolean active,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Products retrieved",
                productService.listForAdmin(search, categoryId, active, pageable)));
    }

    /** Creates a new product with optional multipart images. */
    @PostMapping(value = "/products", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_PRODUCTS)
    @Operation(operationId = "createProduct", summary = "Create a product",
            description = "Multipart: `data` (JSON, required) + `images` (optional). Category must exist.")
    @ApiResponse(responseCode = "201", description = "Product created",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductResponseBody.class)))
    public ResponseEntity<AppResponse<ProductResponse>> createProduct(
            @Parameter(schema = @Schema(implementation = ProductRequest.class))
            @RequestPart("data") @Valid ProductRequest request,
            @RequestPart(value = "images", required = false) List<MultipartFile> images
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Product created successfully",
                        productService.createProduct(request, images)));
    }

    /** Updates an existing product; preserves images if none are uploaded. */
    @PutMapping(value = "/products/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_PRODUCTS)
    @Operation(operationId = "updateProduct", summary = "Update a product",
            description = """
                    Multipart: `data` (JSON, required) + `images` (optional). If no new
                    images, existing are preserved. Renaming regenerates the slug.
                    """)
    @ApiResponse(responseCode = "200", description = "Product updated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductResponseBody.class)))
    public ResponseEntity<AppResponse<ProductResponse>> updateProduct(
            @PathVariable UUID id,
            @Parameter(schema = @Schema(implementation = ProductRequest.class))
            @RequestPart("data") @Valid ProductRequest request,
            @RequestPart(value = "images", required = false) List<MultipartFile> images
    ) {
        return ResponseEntity.ok(AppResponse.success("Product updated successfully",
                productService.updateProduct(id, request, images)));
    }

    /** Toggles a product's active visibility flag (not idempotent). */
    @PatchMapping("/products/{id}/toggle")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_PRODUCTS)
    @Operation(operationId = "toggleProductActive", summary = "Toggle product visibility",
            description = "Flips `isActive`. **Not** idempotent: each call flips the current state.")
    @ApiResponse(responseCode = "200", description = "Visibility updated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PRODUCT_TOGGLED)))
    public ResponseEntity<AppResponse<ProductResponse>> toggleProductActive(@PathVariable UUID id) {
        return ResponseEntity.ok(AppResponse.success("Product visibility updated",
                productService.toggleActive(id)));
    }

    /** Soft-deletes a product by setting {@code deletedAt}. */
    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_PRODUCTS)
    @Operation(operationId = "deleteProduct", summary = "Soft-delete a product",
            description = "Sets `deletedAt`; excluded from catalog queries.")
    @ApiResponse(responseCode = "204", description = "Product deleted")
    public ResponseEntity<Void> deleteProduct(@PathVariable UUID id) {
        productService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }

    /** Deletes a single image from a product. */
    @DeleteMapping("/products/{productId}/images/{imageId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_PRODUCTS)
    @Operation(operationId = "deleteProductImage", summary = "Delete a product image",
            description = "Removes a single image from the product.")
    @ApiResponse(responseCode = "200", description = "Image deleted",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductResponseBody.class)))
    public ResponseEntity<ProductResponse> deleteProductImage(
            @PathVariable UUID productId,
            @PathVariable UUID imageId
    ) {
        return ResponseEntity.ok(
                productService.deleteProductImage(productId, imageId)
        );
    }

    // -------------------------------------------------------------------------
    // Categories
    // -------------------------------------------------------------------------

    /** Lists categories, optionally searched by name or slug. */
    @GetMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CATEGORIES)
    @Operation(operationId = "listAdminCategories", summary = "List categories for administration",
            description = "`search` matches name or slug. Sortable by `name` (default) or `createdAt`.")
    public ResponseEntity<AppResponse<Page<CategoryResponse>>> listCategories(
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Categories retrieved", categoryService.search(search, pageable)));
    }

    /** Creates a new category with a unique slug. */
    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CATEGORIES)
    @Operation(operationId = "createCategory", summary = "Create a category",
            description = "Only `name` is required. The slug is generated from it and must be unique.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = CategoryRequest.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_REQUEST)))
    @ApiResponse(responseCode = "201", description = "Category created",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.CategoryResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_CREATED)))
    @ApiResponse(responseCode = "409", description = "Slug already in use",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.SLUG_CONFLICT)))
    public ResponseEntity<AppResponse<CategoryResponse>> createCategory(
            @Valid @RequestBody CategoryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Category created", categoryService.create(request)));
    }

    /** Updates an existing category; enforces slug uniqueness on change. */
    @PutMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CATEGORIES)
    @Operation(operationId = "updateCategory", summary = "Update a category",
            description = """
                    Updates a category. If renaming changes the slug, it must be unique
                    across the catalog; conflict → `409`. Same validation as create.
                    """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = CategoryRequest.class),
                            examples = @ExampleObject(value = SwaggerExamples.CATEGORY_REQUEST_UPDATE)))
    )
    @ApiResponse(responseCode = "200", description = "Category updated",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.CategoryResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_UPDATED)))
    @ApiResponse(responseCode = "404", description = "Category not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_NOT_FOUND)))
    @ApiResponse(responseCode = "409", description = "Slug already in use by another category",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.SLUG_CONFLICT)))
    public ResponseEntity<AppResponse<CategoryResponse>> updateCategory(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Category updated",
                categoryService.update(id, request)
        ));
    }

    /** Deletes a category if it has no associated products. */
    @DeleteMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CATEGORIES)
    @Operation(operationId = "deleteCategory", summary = "Delete a category",
            description = """
                    Deletes a category. Only allowed when it has **no** associated
                    products; otherwise `409` and nothing is removed. Reassign or
                    delete the products first.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Category deleted",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_DELETED)))
    @ApiResponse(responseCode = "404", description = "Category not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_NOT_FOUND)))
    @ApiResponse(responseCode = "409", description = "Category still has associated products",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_HAS_PRODUCTS)))
    public ResponseEntity<AppResponse<Void>> deleteCategory(@PathVariable UUID id) {
        categoryService.delete(id);
        return ResponseEntity.ok(AppResponse.success("Category deleted", null));
    }

    // -------------------------------------------------------------------------
    // Custom orders
    // -------------------------------------------------------------------------

    /** Lists custom orders, optionally filtered by text and status. */
    @GetMapping("/custom-orders")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CUSTOM_ORDERS)
    @Operation(operationId = "listCustomOrders", summary = "List custom orders",
            description = "`search` matches the description or the customer's name, username or email.")
    public ResponseEntity<AppResponse<Page<CustomOrderResponse>>> listCustomOrders(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) CustomOrderStatus status,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Custom orders retrieved", customOrderService.list(search, status, pageable)));
    }

    /** Returns one custom order with its customer data. */
    @GetMapping("/custom-orders/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CUSTOM_ORDERS)
    @Operation(operationId = "getCustomOrder", summary = "Custom order detail")
    public ResponseEntity<AppResponse<CustomOrderResponse>> getCustomOrder(@PathVariable UUID id) {
        return ResponseEntity.ok(AppResponse.success(
                "Custom order retrieved", customOrderService.getById(id)));
    }

    /** Moves a custom order to another status; invalid transitions yield 409. */
    @PatchMapping("/custom-orders/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_CUSTOM_ORDERS)
    @Operation(operationId = "updateCustomOrderStatus", summary = "Change custom order status")
    public ResponseEntity<AppResponse<CustomOrderResponse>> updateCustomOrderStatus(
            @PathVariable UUID id,
            @Valid @RequestBody CustomOrderStatusRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Custom order updated", customOrderService.updateStatus(id, request.status())));
    }

    // -------------------------------------------------------------------------
    // Orders
    // -------------------------------------------------------------------------

    /** Lists all orders with customer data, optionally filtered. */
    @GetMapping("/orders")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_ORDERS)
    @Operation(operationId = "listAdminOrders", summary = "List orders for administration",
            description = "`search` matches customer name, email, phone or guide; `status`, `from` and `to` "
                    + "(yyyy-MM-dd, both inclusive) filter. Newest first; size up to 100.")
    public ResponseEntity<AppResponse<Page<AdminOrderResponse>>> listOrders(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Orders retrieved", orderService.listForAdmin(search, status, from, to, pageable)));
    }

    /** Returns one order with customer data and totals. */
    @GetMapping("/orders/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_ORDERS)
    @Operation(operationId = "getAdminOrder", summary = "Order detail for administration")
    public ResponseEntity<AppResponse<AdminOrderResponse>> getOrder(@PathVariable UUID id) {
        return ResponseEntity.ok(AppResponse.success("Order retrieved", orderService.getForAdmin(id)));
    }

    /** Marks a paid order as shipped, saving its shipping guide. */
    @PatchMapping("/orders/{id}/ship")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = TAG_ORDERS)
    @Operation(operationId = "shipOrder", summary = "Mark an order as shipped",
            description = "Only `PAID` orders can be shipped. `trackingGuide` is required.")
    public ResponseEntity<AppResponse<AdminOrderResponse>> shipOrder(
            @PathVariable UUID id,
            @Valid @RequestBody ShipOrderRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Order shipped", orderService.ship(id, request.trackingGuide())));
    }
}
