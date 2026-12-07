package com.artelier.api.shared.dto.swagger;

import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsResponse;
import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.stats.dto.response.StatsResponse;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Concrete response wrappers for SpringDoc/OpenAPI schema generation.
 *
 * <p>{@link AppResponse} is generic, so these classes bind its type parameter to
 * concrete response types for API documentation. SpringDoc's schema resolver
 * does not always infer nested generics correctly when they appear only in a
 * controller's return type (e.g. {@code AppResponse<Page<ProductResponse>>}),
 * which leads to schemas rendered as {@code {}} or as the raw {@code Object}.
 * Declaring a concrete subclass per payload type gives SpringDoc a named,
 * fully-resolved type to point {@code @Schema(implementation = ...)} at, and
 * gives Swagger UI a readable schema name (e.g. {@code ProductPageResponseBody})
 * instead of an opaque generic signature.</p>
 *
 * <h2>Why each inner class has a public no-arg constructor</h2>
 * <p>SpringDoc and Jackson may instantiate these classes reflectively when
 * building the schema (to inspect default field values, for example). The
 * constructor is therefore public and delegates to
 * {@link AppResponse#AppResponse(boolean, String, Object)} with benign defaults
 * ({@code success = true}, empty message, {@code null} data). The defaults are
 * never exposed to clients: these classes are only used as schema references in
 * {@code @ApiResponse(content = @Content(schema = @Schema(implementation = ...)))}.
 * They are <strong>not</strong> returned by controllers.</p>
 *
 * <h2>When to add a new wrapper</h2>
 * <p>Add a new inner class whenever a controller documents a return type of
 * {@code AppResponse<X>} and {@code X} (or its nested generics) is not already
 * represented here. If the same payload type is used in several endpoints, a
 * single wrapper is enough.</p>
 *
 * <h2>Naming convention</h2>
 * <ul>
 *   <li>{@code <Type>ResponseBody} for single-object payloads
 *       (e.g. {@link ProductResponseBody}).</li>
 *   <li>{@code <Type>ListResponseBody} for {@code List<Type>} payloads
 *       (e.g. {@link ProductPageResponseBody} uses {@code Page}, see below).</li>
 *   <li>{@code <Type>PageResponseBody} for {@code Page<Type>} payloads
 *       (e.g. {@link OrderPageResponseBody}).</li>
 * </ul>
 *
 * <p>The outer class is {@code final} with a private constructor: it is a pure
 * namespace and must not be instantiated. The inner classes are intentionally
 * {@code static} and non-{@code final} so that frameworks can subclass them if
 * they ever need to (e.g. for proxying in tests).</p>
 */
@SuppressWarnings("ALL")
public final class SwaggerResponses {

    /**
     * Private constructor to prevent instantiation of this namespace class.
     */
    private SwaggerResponses() {
    }

    // =========================================================
    // Authentication
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<AuthResponse>}.
     *
     * <p>Used by authentication endpoints (login, refresh, register) whose
     * payload is a single {@link AuthResponse}.</p>
     */
    public static class AuthResponseBody
            extends AppResponse<AuthResponse> {

        public AuthResponseBody() {
            super(true, "", null);
        }
    }

    // =========================================================
    // Categories
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<CategoryResponse>}.
     *
     * <p>Used by endpoints that return a single category (e.g. create, update,
     * fetch by id).</p>
     */
    public static class CategoryResponseBody
            extends AppResponse<CategoryResponse> {

        public CategoryResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<List<CategoryResponse>>}.
     *
     * <p>Used by endpoints that return the full category collection (no
     * pagination).</p>
     */
    public static class CategoryListResponseBody
            extends AppResponse<List<CategoryResponse>> {

        public CategoryListResponseBody() {
            super(true, "", null);
        }
    }

    // =========================================================
    // Products
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<ProductResponse>}.
     *
     * <p>Used by endpoints that return a single product (e.g. fetch by id,
     * create, update).</p>
     */
    public static class ProductResponseBody
            extends AppResponse<ProductResponse> {

        public ProductResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<Page<ProductResponse>>}.
     *
     * <p>Used by paginated product listings. {@code Page} is a Spring Data type
     * whose JSON shape (content, totalElements, totalPages, number, size, …) is
     * stable but not obvious from the generic signature; the wrapper makes it
     * explicit in Swagger UI.</p>
     */
    public static class ProductPageResponseBody
            extends AppResponse<Page<ProductResponse>> {

        public ProductPageResponseBody() {
            super(true, "", null);
        }
    }

    // =========================================================
    // Orders
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<OrderResponse>}.
     *
     * <p>Used by endpoints that return a single order (e.g. fetch by id, create).</p>
     */
    public static class OrderResponseBody
            extends AppResponse<OrderResponse> {

        public OrderResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<List<OrderResponse>>}.
     *
     * <p>Used by endpoints that return a non-paginated list of orders (e.g. the
     * current user's recent orders, if such an endpoint exists).</p>
     */
    public static class OrderListResponseBody
            extends AppResponse<List<OrderResponse>> {

        public OrderListResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<Page<OrderResponse>>}.
     *
     * <p>Used by paginated order listings (admin or buyer history).</p>
     */
    public static class OrderPageResponseBody
            extends AppResponse<Page<OrderResponse>> {

        public OrderPageResponseBody() {
            super(true, "", null);
        }
    }

    // =========================================================
    // Payments
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<PaymentResponse>}.
     *
     * <p>Used by endpoints that return a single payment (e.g. create, fetch by
     * id).</p>
     */
    public static class PaymentResponseBody
            extends AppResponse<PaymentResponse> {

        public PaymentResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<List<WompiFinancialInstitutionsResponse>>}.
     *
     * <p>Used by the endpoint that lists the financial institutions supported by
     * the Wompi payment provider. The name is kept provider-agnostic
     * ({@code FinancialInstitutionsResponseBody}) in case the integration is
     * swapped, but the payload type is still the Wompi DTO.</p>
     */
    public static class FinancialInstitutionsResponseBody
            extends AppResponse<List<WompiFinancialInstitutionsResponse>> {

        public FinancialInstitutionsResponseBody() {
            super(true, "", null);
        }
    }

    // =========================================================
    // Dashboard statistics
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<StatsResponse>}.
     *
     * <p>Used by the administrative dashboard statistics endpoint.</p>
     */
    public static class StatsResponseBody
            extends AppResponse<StatsResponse> {

        public StatsResponseBody() {
            super(true, "", null);
        }
    }

    // =========================================================
    // Banners
    // =========================================================

    /**
     * Schema wrapper for {@code AppResponse<BannerResponse>}.
     *
     * <p>Used by endpoints that return a single banner (e.g. create, update,
     * fetch by id).</p>
     */
    public static class BannerResponseBody
            extends AppResponse<BannerResponse> {

        public BannerResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<List<BannerResponse>>}.
     *
     * <p>Used by endpoints that return the full banner collection (no
     * pagination).</p>
     */
    public static class BannerListResponseBody
            extends AppResponse<List<BannerResponse>> {

        public BannerListResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<ItemBannerResponse>}.
     *
     * <p>Used by endpoints that return a single item-banner association (e.g.
     * fetch, update, link).</p>
     */
    public static class ItemBannerResponseBody
            extends AppResponse<ItemBannerResponse> {

        public ItemBannerResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<UploadedAssetResponse>}.
     *
     * <p>Used by the upload endpoint that returns the stored asset's metadata
     * (URL, public id, etc.).</p>
     */
    public static class UploadedAssetResponseBody
            extends AppResponse<UploadedAssetResponse> {

        public UploadedAssetResponseBody() {
            super(true, "", null);
        }
    }
}