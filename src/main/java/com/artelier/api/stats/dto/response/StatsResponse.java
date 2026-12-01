package com.artelier.api.stats.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Response containing the aggregated metrics displayed in the administrative
 * dashboard.
 *
 * <p>This is a read-only projection produced by
 * {@link com.artelier.api.stats.service.StatsService}. It is never accepted as
 * request input.</p>
 *
 * <p><strong>Nullability.</strong> {@code topSellingProduct} is {@code null} when
 * no product has been sold yet (e.g. a fresh deployment, or a catalog with no
 * orders). Every other field is always present and non-{@code null}: counters
 * default to {@code 0} and {@code totalSalesThisMonth} to
 * {@link BigDecimal#ZERO} when there is nothing to aggregate, so clients can
 * assume the numerical fields are never {@code null}.</p>
 *
 * <p><strong>Money.</strong> {@code totalSalesThisMonth} is a
 * {@link BigDecimal} because it represents a monetary amount: it must not be
 * converted to {@code double} by consumers, and clients should treat its scale
 * as opaque (the currency is not carried in this DTO — the platform operates in
 * a single currency).</p>
 *
 * @param totalSalesThisMonth sum of paid sales generated during the current UTC
 *                            month; never {@code null}, {@code 0} when none
 * @param pendingOrders       number of orders currently waiting for payment;
 *                            never negative
 * @param activeProducts      number of products currently visible in the
 *                            catalog; never negative
 * @param topSellingProduct   best-selling product, or {@code null} when no
 *                            product has been sold yet
 */
@Schema(
        name = "StatsResponse",
        description = "Aggregated metrics displayed in the administrative dashboard"
)
public record StatsResponse(

        @Schema(
                description = "Sum of paid sales generated during the current UTC month",
                example = "12450.75",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        BigDecimal totalSalesThisMonth,

        @Schema(
                description = "Number of orders waiting for payment",
                example = "8",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        long pendingOrders,

        @Schema(
                description = "Number of products currently visible in the catalog",
                example = "42",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        long activeProducts,

        @Schema(
                description = "Best-selling product, or null when no product has been sold",
                nullable = true
        )
        TopProduct topSellingProduct

) {

    /**
     * Summary of the best-selling product: identifier, display name, and
     * accumulated quantity sold.
     *
     * <p>Only the fields needed by the dashboard are exposed. In particular, the
     * product's price, category, and media are intentionally omitted: the
     * dashboard links to the product detail page for anything richer, avoiding
     * coupling this projection to the catalog's full representation.</p>
     *
     * @param id        unique identifier of the product; never {@code null}
     * @param name      product display name; never {@code null}
     * @param totalSold accumulated quantity sold across all non-cancelled
     *                  orders; always positive
     */
    @Schema(
            name = "TopProduct",
            description = "Best-selling product summary"
    )
    public record TopProduct(

            @Schema(
                    description = "Unique identifier of the product",
                    example = "550e8400-e29b-41d4-a716-446655440000",
                    format = "uuid",
                    requiredMode = Schema.RequiredMode.REQUIRED
            )
            UUID id,

            @Schema(
                    description = "Product display name",
                    example = "Handmade Ceramic Mug",
                    requiredMode = Schema.RequiredMode.REQUIRED
            )
            String name,

            @Schema(
                    description = "Accumulated quantity sold",
                    example = "125",
                    requiredMode = Schema.RequiredMode.REQUIRED
            )
            long totalSold

    ) {}
}