package com.artelier.api.catalog.controller;

import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.dto.response.ProductImageResponse;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.exception.ProductNotFoundException;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Suite consolidada de pruebas web ({@link WebMvcTest}) para {@link ProductController}.
 *
 * <p>Consolida listado paginado, búsqueda (incluyendo casos adversarios y Unicode), detalle por ID,
 * reseñas y resumen de reseñas, reglas de acceso y enrutamiento/métodos HTTP no soportados.</p>
 */
@WebMvcTest(ProductController.class)
@WithSecurity
@DisplayName("ProductController")
class ProductControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-15T10:30:00Z");
    private static final UUID CATEGORY_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440111");
    private static final UUID SAMPLE_PRODUCT_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
    private static final String SLUG = "handmade-ceramic-mug";
    private static final String DETAIL_URI = "/products/" + SLUG + "/p/" + SAMPLE_PRODUCT_ID;
    private static final String REVIEWS_URI = "/products/" + SAMPLE_PRODUCT_ID + "/reviews";
    private static final String REVIEW_SUMMARY_URI = REVIEWS_URI + "/summary";
    private static final String DB_LEAK_TOKEN = "10.0.0.5";
    private static final String SOURCE = "com.artelier.api.catalog.controller.ProductControllerTest#";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private SessionCacheService sessionCacheService;
    @MockitoBean private ProductService productService;

    // ─── Random Data & Fixtures ───────────────────────────────────────────────

    /** Generador de valores aleatorios controlados para fixtures no deterministas. */
    private static final class RandomData {
        private static final List<String> CRAFT_NOUNS = List.of("Mug", "Vase", "Bowl", "Plate", "Pitcher");

        private static ThreadLocalRandom rng() {
            return ThreadLocalRandom.current();
        }

        static int intBetween(int minInclusive, int maxInclusive) {
            return rng().nextInt(minInclusive, maxInclusive + 1);
        }

        static BigDecimal price() {
            double cents = intBetween(500, 25_000) / 100.0;
            return BigDecimal.valueOf(cents).setScale(2, RoundingMode.HALF_UP);
        }

        static String token(String prefix) {
            return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        }

        static String productName() {
            String noun = CRAFT_NOUNS.get(rng().nextInt(CRAFT_NOUNS.size()));
            return "Handmade " + noun + " " + intBetween(100, 999);
        }

        static ReviewSummaryResponse reviewSummary() {
            double rating = Math.round(rng().nextDouble(1.0, 5.0) * 10.0) / 10.0;
            long count = intBetween(1, 500);
            return new ReviewSummaryResponse(rating, count);
        }
    }

    private static CategoryResponse ceramics() {
        return new CategoryResponse(CATEGORY_ID, "Ceramics", "ceramics", "Handmade ceramic products");
    }

    private static ProductResponse product(UUID id, String name, String slug) {
        return new ProductResponse(
                id,
                ceramics(),
                name,
                slug,
                "Beautiful handmade ceramic mug",
                "Crafted by local artisans",
                RandomData.price(),
                StockType.AVAILABLE,
                RandomData.intBetween(1, 50),
                false,
                true,
                CREATED_AT,
                List.of()
        );
    }

    private static ProductResponse randomProduct() {
        return product(UUID.randomUUID(), RandomData.productName(), RandomData.token("slug"));
    }

    private static <T> Page<T> pageOf(List<T> content, int page, int size, long total) {
        return new PageImpl<>(content, PageRequest.of(page, size), total);
    }

    private static <T> Page<T> emptyPage() {
        return pageOf(List.of(), 0, 20, 0);
    }

    private static void assertStandardError(ResultActions actions, HttpStatus status, String message) throws Exception {
        actions.andExpect(status().is(status.value()))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    private static void assertInternalErrorWithoutLeak(ResultActions actions) throws Exception {
        actions.andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Something went wrong"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(content().string(not(containsString(DB_LEAK_TOKEN))));
    }

    @SuppressWarnings("unused")
    static Stream<Arguments> authenticatedUnsupportedMethods() {
        List<String> roles = List.of("BUYER", "ADMIN");
        List<String> methods = List.of("POST", "PUT", "DELETE", "PATCH");
        List<String> uris = List.of("/products", DETAIL_URI, REVIEWS_URI, REVIEW_SUMMARY_URI);
        return roles.stream().flatMap(role -> methods.stream().flatMap(
                method -> uris.stream().map(uri -> arguments(role, method, uri))));
    }

    // ─── GET /products ────────────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /products")
    class GetAll {

        @Test
        @DisplayName("200 – anonymous visitor gets every product field in the standard envelope")
        void mapsAllFields() throws Exception {
            UUID id = UUID.randomUUID();
            ProductResponse expected = product(id, "Handmade Ceramic Mug", SLUG);
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(expected), 0, 20, 1));

            mockMvc.perform(get("/products"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Products retrieved"))
                    .andExpect(jsonPath("$.data.content.length()").value(1))
                    .andExpect(jsonPath("$.data.content[0].id").value(id.toString()))
                    .andExpect(jsonPath("$.data.content[0].name").value(expected.name()))
                    .andExpect(jsonPath("$.data.content[0].slug").value(expected.slug()))
                    .andExpect(jsonPath("$.data.content[0].description").value(expected.description()))
                    .andExpect(jsonPath("$.data.content[0].story").value(expected.story()))
                    .andExpect(jsonPath("$.data.content[0].price").value(expected.price().doubleValue()))
                    .andExpect(jsonPath("$.data.content[0].stockType").value(expected.stockType().name()))
                    .andExpect(jsonPath("$.data.content[0].stockQuantity").value(expected.stockQuantity()))
                    .andExpect(jsonPath("$.data.content[0].isCustomOrder").value(expected.isCustomOrder()))
                    .andExpect(jsonPath("$.data.content[0].isActive").value(expected.isActive()))
                    .andExpect(jsonPath("$.data.content[0].createdAt").exists())
                    .andExpect(jsonPath("$.data.content[0].category.id").value(CATEGORY_ID.toString()))
                    .andExpect(jsonPath("$.data.content[0].category.name").value("Ceramics"))
                    .andExpect(jsonPath("$.data.content[0].category.slug").value("ceramics"))
                    .andExpect(jsonPath("$.data.content[0].images").isArray());
        }

        @Test
        @DisplayName("200 – boolean fields keep documented names (isActive / isCustomOrder)")
        void booleanFieldNames() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(randomProduct()), 0, 20, 1));

            mockMvc.perform(get("/products"))
                    .andExpect(jsonPath("$.data.content[0].isActive").exists())
                    .andExpect(jsonPath("$.data.content[0].isCustomOrder").exists())
                    .andExpect(jsonPath("$.data.content[0].active").doesNotExist())
                    .andExpect(jsonPath("$.data.content[0].customOrder").doesNotExist());
        }

        @Test
        @DisplayName("200 – internal columns (deletedAt, orderItems) are never exposed")
        void internalFieldsAreNotExposed() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(randomProduct()), 0, 20, 1));

            mockMvc.perform(get("/products"))
                    .andExpect(jsonPath("$.data.content[0].deletedAt").doesNotExist())
                    .andExpect(jsonPath("$.data.content[0].orderItems").doesNotExist());
        }

        @Test
        @DisplayName("200 – product images are serialized with their own fields")
        void mapsImages() throws Exception {
            UUID imageId = UUID.randomUUID();
            String url = "https://res.cloudinary.com/artelier/image/upload/products/" + RandomData.token("img") + ".jpg";
            String cloudinaryId = "products/" + RandomData.token("cid");
            ProductResponse withImages = new ProductResponse(
                    UUID.randomUUID(), ceramics(), RandomData.productName(), SLUG,
                    null, null, RandomData.price(), StockType.AVAILABLE, RandomData.intBetween(1, 20),
                    false, true, CREATED_AT,
                    List.of(new ProductImageResponse(imageId, url, cloudinaryId, true, 0))
            );
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(withImages), 0, 20, 1));

            mockMvc.perform(get("/products"))
                    .andExpect(jsonPath("$.data.content[0].images.length()").value(1))
                    .andExpect(jsonPath("$.data.content[0].images[0].id").value(imageId.toString()))
                    .andExpect(jsonPath("$.data.content[0].images[0].url").value(url))
                    .andExpect(jsonPath("$.data.content[0].images[0].cloudinaryId").value(cloudinaryId))
                    .andExpect(jsonPath("$.data.content[0].images[0].isPrimary").value(true))
                    .andExpect(jsonPath("$.data.content[0].images[0].primary").doesNotExist())
                    .andExpect(jsonPath("$.data.content[0].images[0].sortOrder").value(0));
        }

        @Test
        @DisplayName("200 – optional fields (description, story, stockQuantity) may be null and are omitted")
        void optionalFieldsMayBeNull() throws Exception {
            ProductResponse minimal = new ProductResponse(
                    UUID.randomUUID(), ceramics(), "Linen Napkin", "linen-napkin",
                    null, null, RandomData.price(), StockType.UNLIMITED, null,
                    false, true, CREATED_AT, List.of()
            );
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(minimal), 0, 20, 1));

            mockMvc.perform(get("/products"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[0].slug").value("linen-napkin"))
                    .andExpect(jsonPath("$.data.content[0].stockType").value("UNLIMITED"))
                    .andExpect(jsonPath("$.data.content[0].description").doesNotExist())
                    .andExpect(jsonPath("$.data.content[0].story").doesNotExist())
                    .andExpect(jsonPath("$.data.content[0].stockQuantity").doesNotExist());
        }

        @ParameterizedTest(name = "stockType {0} is serialized by name")
        @EnumSource(StockType.class)
        @DisplayName("200 – every stock type is exposed by its enum name")
        void stockTypes(StockType stockType) throws Exception {
            ProductResponse typed = new ProductResponse(
                    UUID.randomUUID(), ceramics(), RandomData.productName(), RandomData.token("prod"),
                    null, null, RandomData.price(), stockType, null,
                    false, true, CREATED_AT, List.of()
            );
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(typed), 0, 20, 1));

            mockMvc.perform(get("/products"))
                    .andExpect(jsonPath("$.data.content[0].stockType").value(stockType.name()));
        }

        @Test
        @DisplayName("200 – keeps the order returned by the service")
        void preservesOrdering() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(
                            product(UUID.randomUUID(), "Third", "third"),
                            product(UUID.randomUUID(), "First", "first"),
                            product(UUID.randomUUID(), "Second", "second")), 0, 20, 3));

            mockMvc.perform(get("/products"))
                    .andExpect(jsonPath("$.data.content[0].slug").value("third"))
                    .andExpect(jsonPath("$.data.content[1].slug").value("first"))
                    .andExpect(jsonPath("$.data.content[2].slug").value("second"));
        }

        @Test
        @DisplayName("200 – page metadata (totals, first/last, number of elements) is exposed")
        void pageMetadata() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(randomProduct(), randomProduct()), 1, 2, 5));

            mockMvc.perform(get("/products").param("page", "1").param("size", "2"))
                    .andExpect(jsonPath("$.data.totalElements").value(5))
                    .andExpect(jsonPath("$.data.totalPages").value(3))
                    .andExpect(jsonPath("$.data.number").value(1))
                    .andExpect(jsonPath("$.data.size").value(2))
                    .andExpect(jsonPath("$.data.numberOfElements").value(2))
                    .andExpect(jsonPath("$.data.first").value(false))
                    .andExpect(jsonPath("$.data.last").value(false))
                    .andExpect(jsonPath("$.data.empty").value(false));
        }

        @Test
        @DisplayName("200 – no products: success with an empty page, not an error")
        void emptyPageIsNotAnError() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class))).thenReturn(emptyPage());

            mockMvc.perform(get("/products"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Products retrieved"))
                    .andExpect(jsonPath("$.data.content").isArray())
                    .andExpect(jsonPath("$.data.content.length()").value(0))
                    .andExpect(jsonPath("$.data.totalElements").value(0))
                    .andExpect(jsonPath("$.data.empty").value(true));
        }

        @Test
        @DisplayName("without parameters: no category filter and default page (0, size 20, unsorted)")
        void defaultsWithoutParameters() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class))).thenReturn(emptyPage());

            mockMvc.perform(get("/products")).andExpect(status().isOk());

            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            verify(productService, times(1)).getAllProducts(isNull(), pageable.capture());
            verifyNoMoreInteractions(productService);
            assertThat(pageable.getValue().getPageNumber()).isZero();
            assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
            assertThat(pageable.getValue().getSort().isUnsorted()).isTrue();
        }

        @Test
        @DisplayName("categoryId, page, size and sort are forwarded to the service")
        void forwardsCategoryAndPagination() throws Exception {
            UUID categoryId = UUID.randomUUID();
            int page = RandomData.intBetween(1, 5);
            int size = RandomData.intBetween(2, 15);
            when(productService.getAllProducts(eq(categoryId), any(Pageable.class))).thenReturn(emptyPage());

            mockMvc.perform(get("/products")
                            .param("categoryId", categoryId.toString())
                            .param("page", String.valueOf(page))
                            .param("size", String.valueOf(size))
                            .param("sort", "price,desc"))
                    .andExpect(status().isOk());

            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            verify(productService).getAllProducts(eq(categoryId), pageable.capture());
            assertThat(pageable.getValue().getPageNumber()).isEqualTo(page);
            assertThat(pageable.getValue().getPageSize()).isEqualTo(size);
            Sort.Order order = pageable.getValue().getSort().getOrderFor("price");
            assertThat(order).isNotNull();
            assertThat(order.getDirection()).isEqualTo(Sort.Direction.DESC);
        }

        @ParameterizedTest(name = "categoryId [{0}] -> 400")
        @ValueSource(strings = {"not-a-uuid", "123", "550e8400-e29b-41d4-a716", "null"})
        @DisplayName("400 – malformed categoryId never reaches the service")
        void malformedCategoryId(String categoryId) throws Exception {
            assertStandardError(
                    mockMvc.perform(get("/products").param("categoryId", categoryId)),
                    HttpStatus.BAD_REQUEST,
                    "Invalid value for parameter 'categoryId'"
            );
            verifyNoInteractions(productService);
        }

        @Test
        @DisplayName("unknown query parameters are ignored")
        void ignoresUnknownParameters() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class))).thenReturn(emptyPage());

            mockMvc.perform(get("/products").param("unknown", RandomData.token("val")))
                    .andExpect(status().isOk());

            verify(productService, times(1)).getAllProducts(isNull(), any(Pageable.class));
        }

        @Test
        @DisplayName("500 – unexpected failure: generic message, internal details never leak")
        void unexpectedFailure() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenThrow(new IllegalStateException("jdbc:postgresql://" + DB_LEAK_TOKEN + " refused"));

            assertInternalErrorWithoutLeak(mockMvc.perform(get("/products")));
        }

        @Test
        @DisplayName("an ArtelierException keeps its own status and message")
        void artelierExceptionIsTranslated() throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class)))
                    .thenThrow(new ArtelierException("Catalog unavailable", HttpStatus.SERVICE_UNAVAILABLE));

            assertStandardError(
                    mockMvc.perform(get("/products")),
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Catalog unavailable"
            );
        }
    }

    // ─── GET /products/search ─────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /products/search")
    class SearchProducts {

        @Test
        @DisplayName("200 – returns search results in the standard envelope and forwards filters/pagination")
        void searchesAndForwardsParameters() throws Exception {
            String term = RandomData.token("mug");
            UUID categoryId = UUID.randomUUID();
            ProductResponse match = randomProduct();
            when(productService.searchProducts(eq(term), eq(categoryId), any(Pageable.class)))
                    .thenReturn(pageOf(List.of(match), 1, 10, 11));

            mockMvc.perform(get("/products/search")
                            .param("term", term)
                            .param("categoryId", categoryId.toString())
                            .param("page", "1")
                            .param("size", "10")
                            .param("sort", "name,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Products retrieved"))
                    .andExpect(jsonPath("$.data.content.length()").value(1))
                    .andExpect(jsonPath("$.data.content[0].id").value(match.id().toString()));

            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            verify(productService).searchProducts(eq(term), eq(categoryId), pageable.capture());
            assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
            assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
            Sort.Order order = pageable.getValue().getSort().getOrderFor("name");
            assertThat(order).isNotNull();
            assertThat(order.getDirection()).isEqualTo(Sort.Direction.ASC);
        }

        @Test
        @DisplayName("400 – missing term is a client error, never a 500")
        void missingTerm() throws Exception {
            mockMvc.perform(get("/products/search"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(productService);
        }

        @ParameterizedTest(name = "categoryId [{0}]")
        @ValueSource(strings = {"abc", "123", "null", "550e8400-e29b-41d4-a716", "' OR 1=1 --"})
        @DisplayName("400 – malformed categoryId never reaches the service")
        void malformedCategoryId(String categoryId) throws Exception {
            mockMvc.perform(get("/products/search").param("term", "mug").param("categoryId", categoryId))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(productService);
        }

        @ParameterizedTest(name = "term [{0}]")
        @ValueSource(strings = {"%", "_", "\\", "' OR '1'='1", "'; DROP TABLE products; --",
                "<script>alert(1)</script>", "cerámica ñandú", "🏺"})
        @DisplayName("200 – hostile and unicode terms reach the service unaltered")
        void hostileTerms(String term) throws Exception {
            when(productService.searchProducts(eq(term), isNull(), any(Pageable.class))).thenReturn(Page.empty());

            mockMvc.perform(get("/products/search").param("term", term))
                    .andExpect(status().isOk());

            verify(productService).searchProducts(eq(term), isNull(), any(Pageable.class));
        }

        @Test
        @DisplayName("500 – unexpected failure: internal details never leak")
        void unexpectedFailure() throws Exception {
            when(productService.searchProducts(any(), any(), any(Pageable.class)))
                    .thenThrow(new IllegalStateException("jdbc:postgresql://" + DB_LEAK_TOKEN + " refused"));

            assertInternalErrorWithoutLeak(mockMvc.perform(get("/products/search").param("term", "mug")));
        }
    }

    // ─── GET /products/{slug}/p/{id} ──────────────────────────────────────────

    @Nested
    @DisplayName("GET /products/{slug}/p/{id}")
    class GetById {

        @Test
        @DisplayName("200 – anonymous visitor gets the product in the standard envelope")
        void mapsAllFields() throws Exception {
            UUID id = UUID.randomUUID();
            ProductResponse expected = product(id, "Handmade Ceramic Mug", SLUG);
            when(productService.getById(id)).thenReturn(expected);

            mockMvc.perform(get("/products/{slug}/p/{id}", SLUG, id))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Product retrieved"))
                    .andExpect(jsonPath("$.data.id").value(id.toString()))
                    .andExpect(jsonPath("$.data.name").value(expected.name()))
                    .andExpect(jsonPath("$.data.slug").value(expected.slug()))
                    .andExpect(jsonPath("$.data.description").value(expected.description()))
                    .andExpect(jsonPath("$.data.story").value(expected.story()))
                    .andExpect(jsonPath("$.data.price").value(expected.price().doubleValue()))
                    .andExpect(jsonPath("$.data.stockType").value(expected.stockType().name()))
                    .andExpect(jsonPath("$.data.stockQuantity").value(expected.stockQuantity()))
                    .andExpect(jsonPath("$.data.isCustomOrder").value(expected.isCustomOrder()))
                    .andExpect(jsonPath("$.data.isActive").value(expected.isActive()))
                    .andExpect(jsonPath("$.data.createdAt").exists())
                    .andExpect(jsonPath("$.data.category.id").value(CATEGORY_ID.toString()))
                    .andExpect(jsonPath("$.data.category.slug").value("ceramics"))
                    .andExpect(jsonPath("$.data.images").isArray())
                    .andExpect(jsonPath("$.data.deletedAt").doesNotExist());
        }

        @Test
        @DisplayName("the slug segment is ignored: only the id reaches the service, exactly once")
        void slugIsIgnored() throws Exception {
            UUID id = UUID.randomUUID();
            when(productService.getById(id)).thenReturn(randomProduct());

            mockMvc.perform(get("/products/{slug}/p/{id}", RandomData.token("old-slug"), id))
                    .andExpect(status().isOk());

            verify(productService, times(1)).getById(id);
            verifyNoMoreInteractions(productService);
        }

        @Test
        @DisplayName("404 – unknown id: error envelope without data")
        void unknownId() throws Exception {
            UUID id = UUID.randomUUID();
            when(productService.getById(id)).thenThrow(ProductNotFoundException.byId(id));

            mockMvc.perform(get("/products/{slug}/p/{id}", SLUG, id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(containsString("Product not found")))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("400 – malformed id never reaches the service")
        void malformedId() throws Exception {
            assertStandardError(
                    mockMvc.perform(get("/products/{slug}/p/{id}", SLUG, "not-a-uuid")),
                    HttpStatus.BAD_REQUEST,
                    "Invalid value for parameter 'id'"
            );
            verifyNoInteractions(productService);
        }

        @Test
        @DisplayName("500 – unexpected failure: generic message without leaks")
        void unexpectedFailure() throws Exception {
            UUID id = UUID.randomUUID();
            when(productService.getById(id))
                    .thenThrow(new IllegalStateException("db down at " + DB_LEAK_TOKEN));

            assertInternalErrorWithoutLeak(mockMvc.perform(get("/products/{slug}/p/{id}", SLUG, id)));
        }
    }

    // ─── GET /products/{id}/reviews ───────────────────────────────────────────

    @Nested
    @DisplayName("GET /products/{id}/reviews")
    class GetProductReviews {

        @Test
        @DisplayName("200 – returns paginated reviews in the standard envelope and forwards pagination")
        void returnsPaginatedReviews() throws Exception {
            UUID productId = UUID.randomUUID();
            int page = RandomData.intBetween(0, 3);
            int size = RandomData.intBetween(5, 20);
            Page<ReviewResponse> expected = emptyPage();
            when(productService.getProductReviews(eq(productId), any(Pageable.class))).thenReturn(expected);

            mockMvc.perform(get("/products/{id}/reviews", productId)
                            .param("page", String.valueOf(page))
                            .param("size", String.valueOf(size))
                            .param("sort", "createdAt,desc"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Product reviews retrieved"))
                    .andExpect(jsonPath("$.data.content").isArray())
                    .andExpect(jsonPath("$.data.empty").value(true));

            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            verify(productService).getProductReviews(eq(productId), pageable.capture());
            assertThat(pageable.getValue().getPageNumber()).isEqualTo(page);
            assertThat(pageable.getValue().getPageSize()).isEqualTo(size);
            Sort.Order order = pageable.getValue().getSort().getOrderFor("createdAt");
            assertThat(order).isNotNull();
            assertThat(order.getDirection()).isEqualTo(Sort.Direction.DESC);
        }

        @Test
        @DisplayName("404 – unknown product id")
        void productNotFound() throws Exception {
            UUID productId = UUID.randomUUID();
            when(productService.getProductReviews(eq(productId), any(Pageable.class)))
                    .thenThrow(ProductNotFoundException.byId(productId));

            mockMvc.perform(get("/products/{id}/reviews", productId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(containsString("Product not found")))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("400 – malformed product id never reaches the service")
        void malformedId() throws Exception {
            assertStandardError(
                    mockMvc.perform(get("/products/{id}/reviews", "not-a-uuid")),
                    HttpStatus.BAD_REQUEST,
                    "Invalid value for parameter 'id'"
            );
            verifyNoInteractions(productService);
        }

        @Test
        @DisplayName("500 – unexpected failure: generic message without leaks")
        void unexpectedFailure() throws Exception {
            UUID productId = UUID.randomUUID();
            when(productService.getProductReviews(eq(productId), any(Pageable.class)))
                    .thenThrow(new IllegalStateException("db down at " + DB_LEAK_TOKEN));

            assertInternalErrorWithoutLeak(mockMvc.perform(get("/products/{id}/reviews", productId)));
        }
    }

    // ─── GET /products/{id}/reviews/summary ───────────────────────────────────

    @Nested
    @DisplayName("GET /products/{id}/reviews/summary")
    class GetProductReviewSummary {

        @Test
        @DisplayName("200 – returns average rating and review count in the standard envelope")
        void returnsReviewSummary() throws Exception {
            UUID productId = UUID.randomUUID();
            ReviewSummaryResponse summary = RandomData.reviewSummary();
            when(productService.getProductReviewSummary(productId)).thenReturn(summary);

            mockMvc.perform(get("/products/{id}/reviews/summary", productId))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Product review summary retrieved"))
                    .andExpect(jsonPath("$.data.averageRating").value(summary.averageRating()))
                    .andExpect(jsonPath("$.data.reviewCount").value(summary.reviewCount()));

            verify(productService).getProductReviewSummary(productId);
        }

        @Test
        @DisplayName("404 – unknown product id")
        void productNotFound() throws Exception {
            UUID productId = UUID.randomUUID();
            when(productService.getProductReviewSummary(productId))
                    .thenThrow(ProductNotFoundException.byId(productId));

            mockMvc.perform(get("/products/{id}/reviews/summary", productId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(containsString("Product not found")))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("400 – malformed product id never reaches the service")
        void malformedId() throws Exception {
            assertStandardError(
                    mockMvc.perform(get("/products/{id}/reviews/summary", "not-a-uuid")),
                    HttpStatus.BAD_REQUEST,
                    "Invalid value for parameter 'id'"
            );
            verifyNoInteractions(productService);
        }

        @Test
        @DisplayName("500 – unexpected failure: generic message without leaks")
        void unexpectedFailure() throws Exception {
            UUID productId = UUID.randomUUID();
            when(productService.getProductReviewSummary(productId))
                    .thenThrow(new IllegalStateException("db down at " + DB_LEAK_TOKEN));

            assertInternalErrorWithoutLeak(mockMvc.perform(get("/products/{id}/reviews/summary", productId)));
        }
    }

    // ─── Access Rules ─────────────────────────────────────────────────────────

    @Nested
    @DisplayName("access rules")
    class AccessRules {

        @ParameterizedTest(name = "authenticated {0} can list products")
        @ValueSource(strings = {"BUYER", "ADMIN"})
        @DisplayName("200 – authenticated users can list products")
        void authenticatedCanList(String role) throws Exception {
            when(productService.getAllProducts(any(), any(Pageable.class))).thenReturn(emptyPage());

            mockMvc.perform(get("/products").with(user("someone").roles(role))).andExpect(status().isOk());

            verify(productService).getAllProducts(isNull(), any(Pageable.class));
        }

        @ParameterizedTest(name = "authenticated {0} can search products")
        @ValueSource(strings = {"BUYER", "ADMIN"})
        @DisplayName("200 – authenticated users can search products")
        void authenticatedCanSearch(String role) throws Exception {
            when(productService.searchProducts(eq("mug"), isNull(), any(Pageable.class))).thenReturn(emptyPage());

            mockMvc.perform(get("/products/search").param("term", "mug").with(user("someone").roles(role)))
                    .andExpect(status().isOk());

            verify(productService).searchProducts(eq("mug"), isNull(), any(Pageable.class));
        }

        @ParameterizedTest(name = "authenticated {0} can read a product")
        @ValueSource(strings = {"BUYER", "ADMIN"})
        @DisplayName("200 – authenticated users can read a product")
        void authenticatedCanRead(String role) throws Exception {
            UUID id = UUID.randomUUID();
            when(productService.getById(id)).thenReturn(randomProduct());

            mockMvc.perform(get("/products/{slug}/p/{id}", SLUG, id).with(user("someone").roles(role)))
                    .andExpect(status().isOk());

            verify(productService).getById(id);
        }

        @ParameterizedTest(name = "authenticated {0} can read product reviews and summary")
        @ValueSource(strings = {"BUYER", "ADMIN"})
        @DisplayName("200 – authenticated users can read product reviews and summary")
        void authenticatedCanReadReviews(String role) throws Exception {
            UUID id = UUID.randomUUID();
            when(productService.getProductReviews(eq(id), any(Pageable.class))).thenReturn(emptyPage());
            when(productService.getProductReviewSummary(id)).thenReturn(RandomData.reviewSummary());

            mockMvc.perform(get("/products/{id}/reviews", id).with(user("someone").roles(role)))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/products/{id}/reviews/summary", id).with(user("someone").roles(role)))
                    .andExpect(status().isOk());

            verify(productService).getProductReviews(eq(id), any(Pageable.class));
            verify(productService).getProductReviewSummary(id);
        }
    }

    // ─── Routing & HTTP Methods ───────────────────────────────────────────────

    @Nested
    @DisplayName("routing")
    class Routing {

        @ParameterizedTest(name = "{0} {1} {2} -> 405")
        @MethodSource(SOURCE + "authenticatedUnsupportedMethods")
        @DisplayName("405 – authenticated caller using a method the product routes do not support")
        void unsupportedMethod(String role, String method, String uri) throws Exception {
            mockMvc.perform(request(HttpMethod.valueOf(method), uri).with(user("someone").roles(role)))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(productService);
        }

        @ParameterizedTest(name = "anonymous {0} {1} -> 401")
        @CsvSource({
                "POST,   /products",
                "PUT,    /products",
                "DELETE, /products",
                "PATCH,  /products",
                "POST,   /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
                "PUT,    /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
                "DELETE, /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
                "PATCH,  /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
                "POST,   /products/550e8400-e29b-41d4-a716-446655440000/reviews",
                "DELETE, /products/550e8400-e29b-41d4-a716-446655440000/reviews/summary"
        })
        @DisplayName("401 – anonymous non-GET requests are rejected before routing")
        void anonymousNonGetIsUnauthorized(String method, String uri) throws Exception {
            mockMvc.perform(request(HttpMethod.valueOf(method), uri))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(productService);
        }

        @ParameterizedTest(name = "GET {0} -> 404")
        @CsvSource({"/products/a/b", "/products/a/b/c"})
        @DisplayName("404 – unknown product path (public GET, no handler) is an error envelope, not a 500")
        void unknownPath(String uri) throws Exception {
            mockMvc.perform(get(uri))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(productService);
        }

        @Test
        @DisplayName("401 – a route not in the public list requires authentication")
        void unlistedRouteRequiresAuthentication() throws Exception {
            mockMvc.perform(get("/product"))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(productService);
        }

        @Test
        @DisplayName("404 – an authenticated user hitting an unknown route gets a 404 envelope")
        void authenticatedUnknownRoute() throws Exception {
            mockMvc.perform(get("/product").with(user("someone").roles("BUYER")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(productService);
        }
    }
}