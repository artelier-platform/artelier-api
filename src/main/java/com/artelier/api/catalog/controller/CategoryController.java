package com.artelier.api.catalog.controller;

import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.service.CategoryService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST controller exposing product category management.
 *
 * <p>All endpoints are mounted under {@code /categories}. The read endpoint is
 * <b>public</b>; the creation endpoint is restricted to {@code ADMIN} users.</p>
 *
 * <h2>Slugs</h2>
 * <p>Every category carries a unique {@code slug} used as a URL-friendly
 * identifier. Slugs must be unique across the whole catalog.</p>
 *
 * <h2>Response conventions</h2>
 * <ul>
 *   <li>Every response is wrapped in {@link AppResponse}
 *       ({@code success}, {@code message}, optional {@code data}).</li>
 *   <li>Errors are translated to {@link AppResponse} with {@code success = false}
 *       by the global exception handler.</li>
 * </ul>
 *
 * @see CategoryService
 */
@AllArgsConstructor
@RestController
@RequestMapping("/categories")
@Tag(
        name = "Categories",
        description = """
                Product category management and catalog classification.
                
                ## Purpose
                
                Categories are used to organize products into logical groups
                and improve catalog navigation, filtering, and discovery.
                
                ## Public Access
                
                Category listings are publicly accessible and do not require authentication.
                
                ## Administration
                
                Creating categories requires:
                
                - Valid JWT authentication
                - `ADMIN` role
                
                ## Slugs
                
                Every category contains a unique `slug` value used as a
                URL-friendly identifier.
                
                Example:
                
                - Name: `Ceramics`
                - Slug: `ceramics`
                
                Slugs must be unique across the catalog.
                """
)
public class CategoryController {

    // =========================================================
    // OpenAPI shared descriptions
    // =========================================================

    private static final String DESC_SERVER_ERROR = "Unexpected server error";
    private static final String DESC_UNAUTHORIZED = "Not authenticated";

    // =========================================================
    // OpenAPI shared examples
    // =========================================================

    private static final String EXAMPLE_UNAUTHORIZED = """
            {
              "success": false,
              "message": "Unauthorized"
            }
            """;

    // =========================================================
    // Dependencies
    // =========================================================

    private final CategoryService categoryService;

    // =========================================================
    // LIST CATEGORIES
    // =========================================================

    /**
     * Retrieves all categories currently available in the catalog.
     *
     * @return {@code 200} with the list of categories
     */
    @GetMapping
    @Operation(
            operationId = "getAllCategories",
            summary = "Get all categories",
            description = """
                    Retrieves all categories currently available in the catalog.
                    
                    ## Usage
                    
                    Categories can be used to:
                    
                    - Populate navigation menus
                    - Build category filters
                    - Organize products in the storefront
                    
                    ## Ordering
                    
                    Categories are returned according to the repository default ordering.
                    
                    ## Authentication
                    
                    This endpoint is public and does not require authentication.
                    """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Categories retrieved successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.CategoryListResponseBody.class),
                    examples = @ExampleObject(
                            name = "categories-list",
                            value = """
                                    {
                                      "success": true,
                                      "message": "Categories fetched",
                                      "data": [
                                        {
                                          "id": "550e8400-e29b-41d4-a716-446655440000",
                                          "name": "Ceramics",
                                          "slug": "ceramics",
                                          "description": "Handmade ceramic products including mugs and bowls"
                                        },
                                        {
                                          "id": "660e8400-e29b-41d4-a716-446655440001",
                                          "name": "Jewelry",
                                          "slug": "jewelry",
                                          "description": "Handcrafted necklaces, rings and bracelets"
                                        }
                                      ]
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "500",
            description = DESC_SERVER_ERROR,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "server-error",
                            value = """
                                    {
                                      "success": false,
                                      "message": "An unexpected error occurred"
                                    }
                                    """
                    )
            )
    )
    public ResponseEntity<AppResponse<List<CategoryResponse>>> getAll() {
        return ResponseEntity.ok(AppResponse.success(
                "Categories fetched",
                categoryService.getAll()
        ));
    }

    // =========================================================
    // CREATE CATEGORY
    // =========================================================

    /**
     * Creates a new category. Restricted to administrators.
     *
     * @param request the category payload
     * @return {@code 201} with the created category
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "createCategory",
            summary = "Create category",
            description = """
                    Creates a new category. Requires an authenticated user with the
                    `ADMIN` role.
                    
                    ## Slug Uniqueness
                    
                    The provided `slug` must be unique across the catalog. Attempting to
                    create a category with an existing slug results in `409 Conflict`.
                    
                    ## Validation
                    
                    - `name`: required, up to 100 characters.
                    - `slug`: required, up to 120 characters, unique.
                    - `description`: optional, up to 500 characters.
                    """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Category payload",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = CategoryRequest.class),
                            examples = @ExampleObject(
                                    name = "category-request",
                                    value = """
                                            {
                                              "name": "Ceramics",
                                              "slug": "ceramics",
                                              "description": "Handmade ceramic products including mugs and bowls"
                                            }
                                            """
                            )
                    )
            )
    )
    @ApiResponse(
            responseCode = "201",
            description = "Category created",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.CategoryResponseBody.class),
                    examples = @ExampleObject(
                            name = "category-created",
                            value = """
                                    {
                                      "success": true,
                                      "message": "Category created",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "name": "Ceramics",
                                        "slug": "ceramics",
                                        "description": "Handmade ceramic products including mugs and bowls"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request payload",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "401",
            description = DESC_UNAUTHORIZED,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "unauthorized", value = EXAMPLE_UNAUTHORIZED)
            )
    )
    @ApiResponse(responseCode = "403", description = "Caller is not an admin")
    @ApiResponse(
            responseCode = "409",
            description = "Slug already in use",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "slug-conflict",
                            value = """
                                    {
                                      "success": false,
                                      "message": "Slug already in use"
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<CategoryResponse>> create(
            @Valid @RequestBody CategoryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Category created", categoryService.create(request)));
    }

    // =========================================================
// UPDATE CATEGORY
// =========================================================

    /**
     * Updates an existing category. Restricted to administrators.
     *
     * @param id      the category identifier
     * @param request the new category payload
     * @return {@code 200} with the updated category
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "updateCategory",
            summary = "Update category",
            description = """
                    Updates an existing category. Requires an authenticated user with the
                    `ADMIN` role.
                    
                    ## Slug Uniqueness
                    
                    If the `slug` is changed, the new value must be unique across the
                    catalog. Attempting to use a slug already owned by another category
                    results in `409 Conflict`.
                    
                    ## Validation
                    
                    - `name`: required, up to 100 characters.
                    - `slug`: required, up to 120 characters, unique.
                    - `description`: optional, up to 500 characters.
                    """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Updated category payload",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = CategoryRequest.class),
                            examples = @ExampleObject(
                                    name = "category-update-request",
                                    value = """
                                            {
                                              "name": "Ceramics & Pottery",
                                              "slug": "ceramics-pottery",
                                              "description": "Handmade ceramic and pottery products"
                                            }
                                            """
                            )
                    )
            )
    )
    @ApiResponse(
            responseCode = "200",
            description = "Category updated",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.CategoryResponseBody.class),
                    examples = @ExampleObject(
                            name = "category-updated",
                            value = """
                                    {
                                      "success": true,
                                      "message": "Category updated",
                                      "data": {
                                        "id": "550e8400-e29b-41d4-a716-446655440000",
                                        "name": "Ceramics & Pottery",
                                        "slug": "ceramics-pottery",
                                        "description": "Handmade ceramic and pottery products"
                                      }
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request payload",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "401",
            description = DESC_UNAUTHORIZED,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "unauthorized", value = EXAMPLE_UNAUTHORIZED)
            )
    )
    @ApiResponse(responseCode = "403", description = "Caller is not an admin")
    @ApiResponse(
            responseCode = "404",
            description = "Category not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "category-not-found",
                            value = """
                                    {
                                      "success": false,
                                      "message": "Category not found: 550e8400-e29b-41d4-a716-446655440000"
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "409",
            description = "Slug already in use by another category",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "slug-conflict",
                            value = """
                                    {
                                      "success": false,
                                      "message": "Slug already in use: ceramics-pottery"
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<CategoryResponse>> update(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryRequest request
    ) {
        return ResponseEntity.ok(AppResponse.success(
                "Category updated",
                categoryService.update(id, request)
        ));
    }

    // =========================================================
// DELETE CATEGORY
// =========================================================

    /**
     * Deletes a category. Restricted to administrators.
     *
     * @param id the category identifier
     * @return {@code 200} with no data
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            operationId = "deleteCategory",
            summary = "Delete category",
            description = """
                    Deletes a category. Requires an authenticated user with the `ADMIN` role.
                    
                    ## Associated products
                    
                    A category can only be deleted when it has no products associated.
                    If the category still has products, the operation fails with
                    `409 Conflict` and nothing is removed, so the catalog is left
                    unchanged. Reassign or delete the products first, then retry.
                    """,
            parameters = @io.swagger.v3.oas.annotations.Parameter(
                    name = "id",
                    description = "Identifier of the category to delete",
                    required = true,
                    example = "550e8400-e29b-41d4-a716-446655440000"
            )
    )
    @ApiResponse(
            responseCode = "200",
            description = "Category deleted",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "category-deleted",
                            value = """
                                    {
                                      "success": true,
                                      "message": "Category deleted",
                                      "data": null
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "401",
            description = DESC_UNAUTHORIZED,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(name = "unauthorized", value = EXAMPLE_UNAUTHORIZED)
            )
    )
    @ApiResponse(responseCode = "403", description = "Caller is not an admin")
    @ApiResponse(
            responseCode = "404",
            description = "Category not found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "category-not-found",
                            value = """
                                    {
                                      "success": false,
                                      "message": "Category not found: 550e8400-e29b-41d4-a716-446655440000"
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(
            responseCode = "409",
            description = "Category still has associated products",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "category-has-products",
                            value = """
                                    {
                                      "success": false,
                                      "message": "Cannot delete category 550e8400-e29b-41d4-a716-446655440000: 12 product(s) are still associated with it"
                                    }
                                    """
                    )
            )
    )
    @ApiResponse(responseCode = "500", description = DESC_SERVER_ERROR)
    public ResponseEntity<AppResponse<Void>> delete(@PathVariable UUID id) {
        categoryService.delete(id);
        return ResponseEntity.ok(AppResponse.success("Category deleted", null));
    }


}