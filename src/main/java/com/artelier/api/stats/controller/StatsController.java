package com.artelier.api.stats.controller;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.swagger.SwaggerExamples;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.stats.dto.response.StatsResponse;
import com.artelier.api.stats.service.StatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
@RestController
@RequestMapping("/admin/stats")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(
        name = "Statistics",
        description = """
        Administrative dashboard metrics.
        Provides aggregated business indicators used by the admin dashboard.
        ## Metrics Included
        | Field | Description |
        |-------|-------------|
        | `totalSalesThisMonth` | Sum of all paid sales generated during the current UTC month |
        | `pendingOrders` | Number of orders waiting for payment |
        | `activeProducts` | Number of products currently visible in the catalog |
        | `topSellingProduct` | Product with the highest quantity sold across all orders |
        ## Access Control
        Only users with the `ADMIN` role can access this endpoint.
        """
)
public class StatsController {
    private static final String DESC_FORBIDDEN = "Access denied — ADMIN role required";
    private static final String MSG_STATS_RETRIEVED = "Statistics retrieved";
    private final StatsService statsService;
    @GetMapping
    @Operation(
            operationId = "getDashboardStats",
            summary = "Get dashboard statistics",
            description = """
            Returns the main metrics displayed in the administrative dashboard.
            ## Access
            Restricted to users with the `ADMIN` role.
            ## Sales Calculation
            `totalSalesThisMonth` includes all paid sales generated since the first day
            of the current UTC month.
            ## Pending Orders
            Counts orders currently in the `PENDING_PAYMENT` status.
            ## Active Products
            Counts products where `isActive = true`.
            ## Top Selling Product
            Returns the product with the highest accumulated quantity sold.
            If no products have been sold yet, `topSellingProduct` is returned as `null`.
            """
    )
    @ApiResponse(
            responseCode = "200",
            description = "Statistics retrieved successfully",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.StatsResponseBody.class),
                    examples = {
                            @ExampleObject(
                                    name = "dashboard-stats",
                                    summary = "Dashboard statistics available",
                                    value = SwaggerExamples.STATS_DASHBOARD
                            ),
                            @ExampleObject(
                                    name = "no-sales-yet",
                                    summary = "No products sold yet",
                                    value = SwaggerExamples.STATS_EMPTY
                            )
                    }
            )
    )
    @ApiResponse(
            responseCode = "403",
            description = DESC_FORBIDDEN,
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(
                            name = "forbidden",
                            value = SwaggerExamples.FORBIDDEN
                    )
            )
    )
    public ResponseEntity<AppResponse<StatsResponse>> getStats() {
        return ResponseEntity.ok(
                AppResponse.success(
                        MSG_STATS_RETRIEVED,
                        statsService.getStats()
                )
        );
    }
}