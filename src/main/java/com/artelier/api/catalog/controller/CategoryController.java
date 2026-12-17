package com.artelier.api.catalog.controller;

import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.service.CategoryService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.swagger.SwaggerExamples;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@RestController
@RequestMapping("/categories")
@SecurityRequirements
@Tag(
        name = "Categories",
        description = """
                Public category catalog. No authentication required.
                | Endpoint | Access |
                |----------|--------|
                | `GET /categories` | Public |
                Administration of categories (`POST`, `PUT`, `DELETE`) is under
                `/admin/categories`.
                """
)
public class CategoryController {

    private final CategoryService categoryService;

    @GetMapping
    @Operation(
            operationId = "getAllCategories",
            summary = "Get all categories",
            description = """
                    Public. Returns all categories in the catalog, in repository default
                    order. Used to populate navigation menus and filters.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Categories retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.CategoryListResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.CATEGORY_LIST)))
    public ResponseEntity<AppResponse<List<CategoryResponse>>> getAll() {
        return ResponseEntity.ok(AppResponse.success(
                "Categories fetched",
                categoryService.getAll()
        ));
    }
}