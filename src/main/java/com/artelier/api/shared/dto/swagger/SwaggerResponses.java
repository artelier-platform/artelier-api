package com.artelier.api.shared.dto.swagger;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.dto.response.PasswordRecoveryResponse;
import com.artelier.api.banner.dto.response.BannerResponse;
import com.artelier.api.banner.dto.response.ItemBannerResponse;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.dto.response.UploadedAssetResponse;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsResponse;
import com.artelier.api.order.dto.response.OrderResponse;
import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.stats.dto.response.StatsResponse;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.dto.response.UserProfileResponse;
import org.springframework.data.domain.Page;
import java.util.List;
@SuppressWarnings("ALL")
public final class SwaggerResponses {
    private SwaggerResponses() {
    }
    public static class AuthResponseBody
            extends AppResponse<AuthResponse> {
        public AuthResponseBody() {
            super(true, "", null);
        }
    }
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
    /**
     * Schema wrapper for {@code AppResponse<UserProfileResponse>}.
     *
     * <p>Used by the profile retrieval and update endpoints.</p>
     */
    public static class UserProfileResponseBody
            extends AppResponse<UserProfileResponse> {
        public UserProfileResponseBody() {
            super(true, "", null);
        }
    }
    /**
     * Schema wrapper for {@code AppResponse<UserEmailResponse>}.
     *
     * <p>Used by the email add, verify, resend and set-primary endpoints.</p>
     */
    public static class UserEmailResponseBody
            extends AppResponse<UserEmailResponse> {
        public UserEmailResponseBody() {
            super(true, "", null);
        }
    }
    /**
     * Schema wrapper for {@code AppResponse<Page<UserProfileResponse>>}.
     *
     * <p>Used by the admin paginated user listing
     * ({@code GET /admin/users}). {@code Page} is a Spring Data type whose JSON
     * shape (content, totalElements, totalPages, number, size, first, last,
     * empty, …) is stable but not obvious from the generic signature; the
     * wrapper makes it explicit in Swagger UI.</p>
     */
    public static class UserProfilePageResponseBody
            extends AppResponse<Page<UserProfileResponse>> {
        public UserProfilePageResponseBody() {
            super(true, "", null);
        }
    }

    /**
     * Schema wrapper for {@code AppResponse<PasswordRecoveryResponse>}.
     *
     * <p>Used by the forgot-password and reset-password endpoints.</p>
     */
    public static class PasswordRecoveryResponseBody
            extends AppResponse<PasswordRecoveryResponse> {

        public PasswordRecoveryResponseBody() {
            super(true, "", null);
        }
    }

    public static class ReviewPageResponseBody
            extends AppResponse<Page<ReviewResponse>> {

        public ReviewPageResponseBody() {
            super(true, "", null);
        }
    }

    public static class ReviewSummaryResponseBody
            extends AppResponse<ReviewSummaryResponse> {

        public ReviewSummaryResponseBody() {
            super(true, "", null);
        }
    }
}