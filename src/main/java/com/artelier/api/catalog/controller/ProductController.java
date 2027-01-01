package com.artelier.api.catalog.controller;

import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.swagger.SwaggerExamples;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RequiredArgsConstructor
@RestController
@RequestMapping("/products")
@SecurityRequirements
@Tag(
        name = "Products",
        description = """
                Public product catalog. No authentication required.
                | Endpoint | Access |
                |----------|--------|
                | `GET /products` | Public |
                | `GET /products/search` | Public |
                | `GET /products/{slug}/p/{id}` | Public |
                ## Stock types
                | Type | Behavior |
                |------|----------|
                | `UNLIMITED` | No stock tracking — always available |
                | `AVAILABLE` | Tracked and decremented on order |
                | `MADE_TO_ORDER` | Tracked, produced on demand |
                ## Slugs
                Auto-generated from the product name and guaranteed unique.
                Updating the name regenerates the slug.
                """
)
public class ProductController {

    private final ProductService productService;

    // ─── Listing & Search ─────────────────────────────────────────────────────

    @GetMapping
    @Operation(
            operationId = "getAllProducts",
            summary = "List products",
            description = """
                    Paginated active products, optionally filtered by category.
                    Standard Spring Data params: `page`, `size`, `sort`.
                    Results are cached by `categoryId + page + size + sort`.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Products retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductPageResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PRODUCT_PAGE)))
    @ApiResponse(responseCode = "400", description = "Invalid query parameter (e.g. malformed category UUID)")
    public ResponseEntity<AppResponse<Page<ProductResponse>>> getAllProducts(
            @RequestParam(required = false) UUID categoryId,
            @ParameterObject Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Products retrieved",
                productService.getAllProducts(categoryId, pageable)
        ));
    }

    @GetMapping("/search")
    @Operation(
            operationId = "searchProducts",
            summary = "Search products",
            description = """
                    Searches active products by name or slug.
                    Supports optional category filtering and pagination.
                    Results are ordered by relevance.
                    Standard Spring Data params: `page`, `size`, `sort`.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Products retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductPageResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PRODUCT_PAGE)))
    @ApiResponse(responseCode = "400", description = "Invalid search parameters")
    public ResponseEntity<AppResponse<Page<ProductResponse>>> searchProducts(
            @RequestParam String term,
            @RequestParam(required = false) UUID categoryId,
            @ParameterObject Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Products retrieved",
                productService.searchProducts(term, categoryId, pageable)
        ));
    }

    // ─── Detail ───────────────────────────────────────────────────────────────

    @GetMapping("/{slug}/p/{id}")
    @Operation(
            operationId = "getProductById",
            summary = "Get product by ID",
            description = """
                    Returns a single product by its ID.
                    The `{slug}` path segment is **decorative** (readable, SEO-friendly URLs)
                    and is never validated: the product is resolved only by `{id}`, so an old
                    or misspelled slug still returns `200`.
                    The response always carries the canonical `slug`; clients should compare it
                    with the one in the URL and redirect to the canonical URL when they differ.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Product found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.ProductResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PRODUCT_DETAIL)))
    @ApiResponse(responseCode = "404", description = "Product not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.PRODUCT_NOT_FOUND)))
    public ResponseEntity<AppResponse<ProductResponse>> getById(
            @SuppressWarnings("java:S1172") // slug is decorative: the product is resolved by id
            @Parameter(description = "Decorative URL segment. Any value is accepted; the product is resolved by id.",
                    example = "handmade-ceramic-mug")
            @PathVariable String slug,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(AppResponse.success("Product retrieved", productService.getById(id)));
    }

    @GetMapping("/{id}/reviews")
    @Operation(
            operationId = "getProductReviews",
            summary = "List product reviews",
            description = """
                Returns a paginated list of reviews associated with a product.
                Public endpoint. Supports standard Spring Data pagination:
                page, size and sort.
                """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Product reviews retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(
                            implementation = SwaggerResponses.ReviewPageResponseBody.class
                    )
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Product not found"
    )
    public ResponseEntity<AppResponse<Page<ReviewResponse>>> getProductReviews(
            @PathVariable UUID id,
            @ParameterObject Pageable pageable
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Product reviews retrieved",
                productService.getProductReviews(id, pageable)
        ));
    }

    @GetMapping("/{id}/reviews/summary")
    @Operation(
            operationId = "getProductReviewSummary",
            summary = "Get product review summary",
            description = "Returns the average rating and total review count for a product."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Product review summary retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ReviewSummaryResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Product not found"
    )
    public ResponseEntity<AppResponse<ReviewSummaryResponse>> getProductReviewSummary(
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Product review summary retrieved",
                productService.getProductReviewSummary(id)
        ));
    }
}