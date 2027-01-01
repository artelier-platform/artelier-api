
package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.exception.CategoryNotFoundException;
import com.artelier.api.catalog.exception.ProductImageNotFoundException;
import com.artelier.api.catalog.exception.ProductNotFoundException;
import com.artelier.api.catalog.mapper.ProductMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.ProductServiceImpl;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.NullArgumentException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Consolidated unit and Spring cache test suite for {@link ProductServiceImpl}.
 *
 * <p>Validates orchestration, stock rules, review delegations, search/page
 * sanitizing, single-image removal, and {@code products} cache isolation/eviction.
 * Real SQL semantics remain in {@code ProductSearchIntegrationTest}.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProductService")
class ProductServiceTest {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");
    private static final int MAX_PAGE_SIZE = 100;
    private static final String SOURCE = "com.artelier.api.catalog.service.ProductServiceTest#";

    @Mock private ProductImageService productImageService;
    @Mock private CategoryRepository categoryRepository;
    @Mock private ProductRepository productRepository;
    @Mock private ProductMapper productMapper;
    @Mock private ReviewService reviewService;

    private ProductServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProductServiceImpl(
                productImageService,
                categoryRepository,
                productRepository,
                productMapper,
                reviewService
        );
    }

    // -------------------------------------------------------------------------
    // Read & search operations
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("listForAdmin(search, categoryId, active, pageable)")
    class ListForAdmin {

        @Test
        @DisplayName("maps the page and sanitizes size and sort")
        void mapsAndSanitizes() {
            Product inactive = product(RandomData.productName(), RandomData.token("x"), false);
            ProductResponse mapped = response(inactive.getName());
            when(productRepository.findAll(anySpec(), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(inactive)));
            when(productMapper.toResponse(inactive)).thenReturn(mapped);

            Page<ProductResponse> result = service.listForAdmin(
                    null, null, null, PageRequest.of(0, 500, Sort.by("password")));

            assertEquals(List.of(mapped), result.getContent());
            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(productRepository).findAll(anySpec(), captor.capture());
            assertEquals(100, captor.getValue().getPageSize());
            assertEquals(Sort.by(Sort.Direction.DESC, "createdAt"), captor.getValue().getSort());
        }

        @Test
        @DisplayName("rejects a null pageable without querying")
        void rejectsNullPageable() {
            assertThrows(NullArgumentException.class,
                    () -> service.listForAdmin(null, null, null, null));
            verifyNoInteractions(productRepository);
        }
    }

    @Nested
    @DisplayName("getAllProducts(categoryId, pageable)")
    class GetAllProducts {

        private final Pageable requested = PageRequest.of(1, 5, Sort.by("name"));

        @Test
        @DisplayName("lists ONLY active products, maps each one and keeps the paging data")
        void listsActiveProducts() {
            long total = RandomData.intBetween(6, 50);
            Product a = product(RandomData.productName(), RandomData.token("a"), true);
            Product b = product(RandomData.productName(), RandomData.token("b"), true);
            ProductResponse responseA = response(a.getName());
            ProductResponse responseB = response(b.getName());
            when(productRepository.findByIsActiveTrue(any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(a, b), requested, total));
            when(productMapper.toResponse(a)).thenReturn(responseA);
            when(productMapper.toResponse(b)).thenReturn(responseB);

            Page<ProductResponse> result = service.getAllProducts(null, requested);

            assertEquals(List.of(responseA, responseB), result.getContent());
            assertEquals(total, result.getTotalElements());
            assertEquals(requested.getPageNumber(), result.getNumber());
            assertEquals(requested.getPageSize(), result.getSize());
            verify(productRepository, never()).findAll(any(Pageable.class));
            verify(productRepository, never()).findByCategoryIdAndIsActiveTrue(any(), any(Pageable.class));
        }

        @Test
        @DisplayName("with categoryId it lists ONLY the active products of that category")
        void listsActiveProductsOfCategory() {
            UUID categoryId = UUID.randomUUID();
            Product a = product(RandomData.productName(), RandomData.token("a"), true);
            ProductResponse responseA = response(a.getName());
            when(productRepository.findByCategoryIdAndIsActiveTrue(eq(categoryId), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(a), requested, 6));
            when(productMapper.toResponse(a)).thenReturn(responseA);

            Page<ProductResponse> result = service.getAllProducts(categoryId, requested);

            assertEquals(List.of(responseA), result.getContent());
            verify(productRepository, never()).findAll(any(Pageable.class));
            verify(productRepository, never()).findByIsActiveTrue(any(Pageable.class));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(SOURCE + "sanitizationCases")
        @DisplayName("the pageable is sanitized before it reaches the repository")
        void sanitizesPageable(String label, Pageable input, Pageable expected) {
            lenient().when(productRepository.findByIsActiveTrue(any(Pageable.class))).thenReturn(Page.empty());

            service.getAllProducts(null, input);

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(productRepository).findByIsActiveTrue(captor.capture());
            assertEquals(expected, captor.getValue());
        }

        @Test
        @DisplayName("the same sanitizing applies when filtering by category")
        void sanitizesPageableWithCategory() {
            UUID categoryId = UUID.randomUUID();
            lenient().when(productRepository.findByCategoryIdAndIsActiveTrue(eq(categoryId), any(Pageable.class)))
                    .thenReturn(Page.empty());

            service.getAllProducts(categoryId, PageRequest.of(0, 5000, Sort.by("password")));

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(productRepository).findByCategoryIdAndIsActiveTrue(eq(categoryId), captor.capture());
            assertEquals(PageRequest.of(0, MAX_PAGE_SIZE, DEFAULT_SORT), captor.getValue());
        }

        @Test
        @DisplayName("an empty page is returned as is and the mapper is never called")
        void emptyPage() {
            when(productRepository.findByIsActiveTrue(any(Pageable.class))).thenReturn(Page.empty(requested));

            assertTrue(service.getAllProducts(null, requested).isEmpty());
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("a repository failure is propagated untouched")
        void repositoryFailure() {
            when(productRepository.findByIsActiveTrue(any(Pageable.class)))
                    .thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrows(DataAccessResourceFailureException.class,
                    () -> service.getAllProducts(null, requested));
        }

        @Test
        @DisplayName("a mapper failure is not swallowed")
        void mapperFailure() {
            Product broken = product(RandomData.productName(), RandomData.token("broken"), true);
            when(productRepository.findByIsActiveTrue(any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(broken), requested, 6));
            when(productMapper.toResponse(broken)).thenThrow(new IllegalStateException("cannot map"));

            assertThrows(IllegalStateException.class, () -> service.getAllProducts(null, requested));
        }
    }

    @Nested
    @DisplayName("getById(id)")
    class GetById {

        @Test
        @DisplayName("returns the mapped product when the id belongs to an active product")
        void found() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            ProductResponse expected = response(mug.getName());
            when(productRepository.findById(mug.getId())).thenReturn(Optional.of(mug));
            when(productMapper.toResponse(mug)).thenReturn(expected);

            assertSame(expected, service.getById(mug.getId()));
        }

        @Test
        @DisplayName("404 - an INACTIVE product is not visible in the public catalog")
        void inactiveProductIsHidden() {
            Product hidden = product(RandomData.productName(), RandomData.token("hidden"), false);
            UUID hiddenId = hidden.getId();
            when(productRepository.findById(hiddenId)).thenReturn(Optional.of(hidden));

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.getById(hiddenId));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("404 - unknown id: ProductNotFoundException carrying the id, mapper never called")
        void unknownId() {
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.empty());

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.getById(id));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(id, exception.getProductId());
            verifyNoInteractions(productMapper);
        }

        @ParameterizedTest(name = "id = {0}")
        @NullSource
        @DisplayName("a null id is a caller error and never reaches the repository")
        void nullId(UUID id) {
            assertThrows(NullArgumentException.class, () -> service.getById(id));
            verifyNoInteractions(productRepository, productMapper);
        }
    }

    @Nested
    @DisplayName("searchProducts(term, categoryId, pageable)")
    class SearchProducts {

        private final String term = RandomData.token("query");

        @BeforeEach
        void stubSearchPage() {
            lenient().when(productRepository.findAll(anySpec(), any(Pageable.class)))
                    .thenReturn(Page.empty());
        }

        private Pageable searchWith(Pageable input) {
            return searchWith(term, null, input);
        }

        private Pageable searchWith(String searchTerm, UUID categoryId, Pageable input) {
            service.searchProducts(searchTerm, categoryId, input);
            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(productRepository).findAll(anySpec(), captor.capture());
            return captor.getValue();
        }

        @ParameterizedTest(name = "term [{0}]")
        @ValueSource(strings = {"", " ", "     ", "\t", "\n", " \t\r\n "})
        @DisplayName("a blank term is rejected instead of returning the whole catalog")
        void blankTermIsRejected(String blankTerm) {
            Pageable pageable = PageRequest.of(0, 20);
            ArtelierException exception = assertThrows(ArtelierException.class,
                    () -> service.searchProducts(blankTerm, null, pageable));

            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
            verifyNoInteractions(productRepository);
        }

        @Test
        @DisplayName("a null term is a caller error")
        void nullTerm() {
            Pageable pageable = PageRequest.of(0, 20);
            assertThrows(NullArgumentException.class,
                    () -> service.searchProducts(null, null, pageable));
            verifyNoInteractions(productRepository);
        }

        @Test
        @DisplayName("a null pageable is a caller error")
        void nullPageable() {
            assertThrows(NullArgumentException.class,
                    () -> service.searchProducts(term, null, null));
            verifyNoInteractions(productRepository);
        }

        @ParameterizedTest(name = "size {0}")
        @MethodSource(SOURCE + "allowedPageSizes")
        @DisplayName("page sizes within policy bounds are preserved")
        void preservesAllowedPageSize(int size) {
            assertEquals(size, searchWith(PageRequest.of(0, size)).getPageSize());
        }

        @ParameterizedTest(name = "size {0}")
        @MethodSource(SOURCE + "oversizedPageSizes")
        @DisplayName("page size is clamped to 100, as in the product listing")
        void clampsPageSize(int size) {
            assertEquals(MAX_PAGE_SIZE, searchWith(PageRequest.of(0, size)).getPageSize());
        }

        @ParameterizedTest(name = "sort by {0}")
        @ValueSource(strings = {"password", "deletedAt", "category.name", "orderItems", "name;DROP TABLE products"})
        @DisplayName("internal, unknown or hostile sort properties never reach the database")
        void dropsForbiddenSort(String property) {
            Pageable sent = searchWith(PageRequest.of(0, 20, Sort.by(property)));

            assertNull(sent.getSort().getOrderFor(property));
        }

        @ParameterizedTest(name = "sort by {0} {1}")
        @MethodSource(SOURCE + "allowedSorts")
        @DisplayName("allowed sort properties and the page number survive sanitizing")
        void keepsAllowedSort(String property, Sort.Direction direction) {
            int page = RandomData.intBetween(1, 9);
            int size = RandomData.intBetween(5, 30);
            Pageable sent = searchWith(PageRequest.of(page, size, Sort.by(direction, property)));

            assertEquals(page, sent.getPageNumber());
            Sort.Order order = sent.getSort().getOrderFor(property);
            assertNotNull(order);
            assertEquals(direction, order.getDirection());
        }

        @Test
        @DisplayName("a client-unsorted search strips sort metadata so relevance ordering applies cleanly")
        void stripsSortWhenClientDoesNotSort() {
            Pageable sent = searchWith(PageRequest.of(2, 15));

            assertEquals(2, sent.getPageNumber());
            assertEquals(15, sent.getPageSize());
            assertEquals(Sort.unsorted(), sent.getSort());
        }

        @Test
        @DisplayName("a category filter is accepted and delegates to the repository")
        void acceptsCategoryFilter() {
            UUID categoryId = UUID.randomUUID();

            Pageable sent = searchWith(term, categoryId, PageRequest.of(0, 20));

            assertEquals(20, sent.getPageSize());
        }

        @Test
        @DisplayName("a repository failure is propagated untouched")
        void repositoryFailure() {
            Pageable pageable = PageRequest.of(0, 20);
            when(productRepository.findAll(anySpec(), any(Pageable.class)))
                    .thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrows(DataAccessResourceFailureException.class,
                    () -> service.searchProducts(term, null, pageable));
        }
    }

    @Nested
    @DisplayName("review delegations")
    class ReviewDelegations {

        @Test
        @DisplayName("getProductReviews delegates directly to ReviewService")
        void delegatesProductReviews() {
            UUID productId = UUID.randomUUID();
            Pageable pageable = PageRequest.of(RandomData.intBetween(0, 4), RandomData.intBetween(5, 25));
            Page<ReviewResponse> expected = Page.empty(pageable);
            when(reviewService.getProductReviews(productId, pageable)).thenReturn(expected);

            assertSame(expected, service.getProductReviews(productId, pageable));
            verify(reviewService).getProductReviews(productId, pageable);
        }

        @Test
        @DisplayName("getProductReviewSummary delegates directly to ReviewService")
        void delegatesProductReviewSummary() {
            UUID productId = UUID.randomUUID();
            ReviewSummaryResponse expected = RandomData.reviewSummary();
            when(reviewService.getProductSummary(productId)).thenReturn(expected);

            assertSame(expected, service.getProductReviewSummary(productId));
            verify(reviewService).getProductSummary(productId);
        }
    }

    // -------------------------------------------------------------------------
    // Write operations & stock rules
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("createProduct(request, images)")
    class CreateProduct {

        @Test
        @DisplayName("404 - unknown category: CategoryNotFoundException, nothing saved, mapped or attached")
        void categoryNotFound() {
            UUID categoryId = UUID.randomUUID();
            ProductRequest request = request(categoryId, RandomData.productName(), null);
            List<MultipartFile> files = List.of(file(RandomData.token("img")));

            CategoryNotFoundException exception = assertThrows(CategoryNotFoundException.class,
                    () -> service.createProduct(request, files));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(categoryId, exception.getCategoryId());
            assertNothingSavedOrDelegated();
        }

        @Test
        @DisplayName("maps the request into a NEW entity, attaches the images, saves and maps the SAVED entity")
        void createsProduct() {
            UUID categoryId = UUID.randomUUID();
            Category category = stubCategory(categoryId);
            Product entity = stubToEntity();
            Product persisted = product("Handmade Mug", "handmade-mug", true);
            ProductResponse expected = response("handmade-mug");
            when(productRepository.save(entity)).thenReturn(persisted);
            when(productMapper.toResponse(persisted)).thenReturn(expected);
            List<ProductImageRequest> metadata = List.of(new ProductImageRequest(true, 0));
            List<MultipartFile> files = List.of(file(RandomData.token("img")));
            ProductRequest request = request(categoryId, "Handmade Mug", metadata);

            ProductResponse result = service.createProduct(request, files);

            assertSame(expected, result);
            verify(productMapper).toEntity(request, category, "handmade-mug");
            InOrder order = inOrder(productImageService, productRepository);
            order.verify(productImageService).attachImages(entity, files, metadata);
            order.verify(productRepository).save(entity);
        }

        @Test
        @DisplayName("without files the image service is still asked (it decides what an empty list means)")
        void delegatesEvenWithoutFiles() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            Product entity = stubToEntity();
            stubSaveAndMap();

            service.createProduct(request(categoryId, RandomData.productName(), null), null);

            verify(productImageService).attachImages(entity, null, null);
        }

        @Test
        @DisplayName("an image failure is propagated and nothing is saved")
        void imageFailureStopsBeforeSaving() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            Product entity = stubToEntity();
            when(productImageService.attachImages(eq(entity), any(), any()))
                    .thenThrow(ArtelierException.badRequest("Only one image can be the primary one"));
            ProductRequest request = request(categoryId, RandomData.productName(), null);
            List<MultipartFile> files = List.of(file(RandomData.token("img")));

            expectBadRequest(() -> service.createProduct(request, files));

            verify(productRepository, never()).save(any(Product.class));
            verify(productMapper, never()).toResponse(any(Product.class));
        }

        @Test
        @DisplayName("saving fails after images were attached: uploaded assets are deleted and error propagated")
        void saveFailureCleansUploadedAssets() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            Product entity = stubToEntity();
            when(productRepository.save(entity)).thenThrow(new DataAccessResourceFailureException("db down"));
            ProductRequest request = request(categoryId, RandomData.productName(), null);
            List<MultipartFile> files = List.of(file(RandomData.token("img")));

            assertThrows(DataAccessResourceFailureException.class,
                    () -> service.createProduct(request, files));

            verify(productImageService).deleteAssets(entity.getImages());
            verify(productMapper, never()).toResponse(any(Product.class));
        }
    }

    @Nested
    @DisplayName("stock rules (mirror of chk_stock_quantity)")
    class StockRules {

        private final UUID productId = UUID.randomUUID();
        private final UUID categoryId = UUID.randomUUID();

        @BeforeEach
        void setUpCatalogStubs() {
            Product existing = product(RandomData.productName(), RandomData.token("old"), true);
            lenient().when(productRepository.findById(productId)).thenReturn(Optional.of(existing));
            stubCategory(categoryId);
            stubSaveAndMap();
            stubToEntity();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "UNLIMITED,0", "MADE_TO_ORDER,5"},
                nullValues = "NULL")
        @DisplayName("400 on create - combinations the database would reject must never reach it")
        void invalidCombinationOnCreate(StockType type, Integer quantity) {
            ProductRequest request = request(categoryId, RandomData.productName(), type, quantity);
            List<MultipartFile> files = List.of(file(RandomData.token("img")));

            expectBadRequest(() -> service.createProduct(request, files));

            assertNothingSavedOrDelegated();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "UNLIMITED,0", "MADE_TO_ORDER,5"},
                nullValues = "NULL")
        @DisplayName("400 on update - same rule, and nothing is saved or touched")
        void invalidCombinationOnUpdate(StockType type, Integer quantity) {
            ProductRequest request = request(categoryId, RandomData.productName(), type, quantity);
            List<MultipartFile> files = List.of(file(RandomData.token("img")));

            expectBadRequest(() -> service.updateProduct(productId, request, files));

            assertNothingSavedOrDelegated();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,0", "AVAILABLE,10", "UNLIMITED,NULL", "MADE_TO_ORDER,NULL"}, nullValues = "NULL")
        @DisplayName("valid combinations reach the repository")
        void validCombinations(StockType type, Integer quantity) {
            service.createProduct(request(categoryId, RandomData.productName(), type, quantity), null);

            verify(productRepository).save(any(Product.class));
        }
    }

    @Nested
    @DisplayName("updateProduct(productId, request, images)")
    class UpdateProduct {

        private final UUID productId = UUID.randomUUID();
        private final UUID categoryId = UUID.randomUUID();
        private Product existing;

        @BeforeEach
        void setUpProductLookup() {
            existing = product(RandomData.productName(), RandomData.token("old"), true);
            lenient().when(productRepository.findById(productId)).thenReturn(Optional.of(existing));
        }

        @Test
        @DisplayName("404 - unknown product: ProductNotFoundException carrying the id, nothing saved or delegated")
        void productNotFound() {
            UUID unknown = UUID.randomUUID();
            when(productRepository.findById(unknown)).thenReturn(Optional.empty());
            ProductRequest request = request(categoryId, RandomData.productName(), null);
            List<MultipartFile> files = List.of(file(RandomData.token("img")));

            ProductNotFoundException exception = assertThrows(ProductNotFoundException.class,
                    () -> service.updateProduct(unknown, request, files));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(unknown, exception.getProductId());
            assertNothingSavedOrDelegated();
        }

        @Test
        @DisplayName("404 - unknown category: CategoryNotFoundException, nothing saved or delegated")
        void categoryNotFound() {
            ProductRequest request = request(categoryId, RandomData.productName(), null);
            List<MultipartFile> files = List.of(file(RandomData.token("new")));

            CategoryNotFoundException exception = assertThrows(CategoryNotFoundException.class,
                    () -> service.updateProduct(productId, request, files));

            assertEquals(categoryId, exception.getCategoryId());
            assertNothingSavedOrDelegated();
        }

        @Test
        @DisplayName("without files: updates the entity through the mapper (slug regenerated) and keeps the images")
        void updatesWithoutTouchingImages() {
            Category newCategory = stubCategory(categoryId);
            ProductResponse expected = stubSaveAndMap();
            ProductRequest request = request(categoryId, "New Name", null);

            ProductResponse result = service.updateProduct(productId, request, null);

            assertSame(expected, result);
            verify(productMapper).updateEntity(request, newCategory, "new-name", existing);
            verify(productRepository).save(existing);
            verify(productImageService, never()).replaceImages(any(), any(), any());
        }

        @ParameterizedTest(name = "files = {0}")
        @NullAndEmptySource
        @DisplayName("null or empty file list: images are not replaced")
        void emptyFilesKeepImages(List<MultipartFile> files) {
            stubCategory(categoryId);
            stubSaveAndMap();

            service.updateProduct(productId, request(categoryId, RandomData.productName(), null), files);

            verify(productImageService, never()).replaceImages(any(), any(), any());
        }

        @Test
        @DisplayName("with files: images are replaced BEFORE the entity is updated and saved")
        void replacesImages() {
            Category newCategory = stubCategory(categoryId);
            stubSaveAndMap();
            List<ProductImageRequest> metadata = List.of(new ProductImageRequest(true, 2));
            List<MultipartFile> files = List.of(file(RandomData.token("new")));
            ProductRequest request = request(categoryId, "Handmade Mug", metadata);

            service.updateProduct(productId, request, files);

            InOrder order = inOrder(productImageService, productMapper, productRepository);
            order.verify(productImageService).replaceImages(existing, files, metadata);
            order.verify(productMapper).updateEntity(request, newCategory, "handmade-mug", existing);
            order.verify(productRepository).save(existing);
        }

        @Test
        @DisplayName("an image failure while replacing is propagated and nothing is saved")
        void imageFailureStopsBeforeSaving() {
            stubCategory(categoryId);
            List<MultipartFile> files = List.of(file(RandomData.token("bad")));
            when(productImageService.replaceImages(eq(existing), any(), any()))
                    .thenThrow(ArtelierException.badRequest("invalid image"));
            ProductRequest request = request(categoryId, RandomData.productName(), null);

            expectBadRequest(() -> service.updateProduct(productId, request, files));

            verify(productRepository, never()).save(any(Product.class));
            verify(productMapper, never()).toResponse(any(Product.class));
        }

        @Test
        @DisplayName("a failure while saving is propagated and the response is never mapped")
        void saveFailure() {
            stubCategory(categoryId);
            when(productRepository.save(existing)).thenThrow(new OptimisticLockingFailureException("stale"));
            ProductRequest request = request(categoryId, RandomData.productName(), null);

            assertThrows(OptimisticLockingFailureException.class,
                    () -> service.updateProduct(productId, request, null));

            verify(productMapper, never()).toResponse(any(Product.class));
        }
    }

    @Nested
    @DisplayName("deleteProductImage(productId, imageId)")
    class DeleteProductImage {

        @Test
        @DisplayName("404 - unknown product: ProductNotFoundException, nothing saved or mapped")
        void productNotFound() {
            UUID productId = UUID.randomUUID();
            UUID imageId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.empty());

            ProductNotFoundException exception = assertThrows(ProductNotFoundException.class,
                    () -> service.deleteProductImage(productId, imageId));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(productId, exception.getProductId());
            verifyNoInteractions(productImageService, productMapper);
            verify(productRepository, never()).save(any(Product.class));
        }

        @Test
        @DisplayName("delegates deletion to ProductImageService, saves and returns mapped product")
        void deletesImageAndSaves() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            UUID imageId = UUID.randomUUID();
            ProductResponse expected = stubSaveAndMap();
            when(productRepository.findById(mug.getId())).thenReturn(Optional.of(mug));

            ProductResponse result = service.deleteProductImage(mug.getId(), imageId);

            assertSame(expected, result);
            verify(productImageService).deleteImage(mug, imageId);
            verify(productRepository).save(mug);
        }

        @Test
        @DisplayName("propagates ProductImageNotFoundException without saving")
        void imageNotFound() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            UUID imageId = UUID.randomUUID();
            when(productRepository.findById(mug.getId())).thenReturn(Optional.of(mug));
            doThrow(ProductImageNotFoundException.byId(imageId))
                    .when(productImageService).deleteImage(mug, imageId);

            assertThrows(ProductImageNotFoundException.class,
                    () -> service.deleteProductImage(mug.getId(), imageId));

            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productMapper);
        }
    }

    @Nested
    @DisplayName("deleteProduct(productId)")
    class DeleteProduct {

        @Test
        @DisplayName("404 - unknown (or already soft-deleted) product: ProductNotFoundException, nothing saved")
        void notFound() {
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.empty());

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.deleteProduct(id));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(id, exception.getProductId());
            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productImageService);
        }

        @Test
        @DisplayName("soft delete: stamps deletedAt with the current instant and saves; never a physical delete")
        void softDeletes() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.of(mug));
            Instant before = Instant.now();

            service.deleteProduct(id);

            Instant after = Instant.now();
            assertNotNull(mug.getDeletedAt());
            assertFalse(mug.getDeletedAt().isBefore(before));
            assertFalse(mug.getDeletedAt().isAfter(after));
            verify(productRepository).save(mug);
            verify(productRepository, never()).delete(any(Product.class));
            verify(productRepository, never()).deleteById(any());
            verify(productRepository, never()).deleteAll();
        }

        @Test
        @DisplayName("the product's Cloudinary assets are deleted through the image service")
        void deletesAssets() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.of(mug));

            service.deleteProduct(id);

            verify(productImageService).deleteAssets(mug.getImages());
        }

        @Test
        @DisplayName("a failure while saving is propagated")
        void saveFailure() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.of(mug));
            when(productRepository.save(mug)).thenThrow(new OptimisticLockingFailureException("stale"));

            assertThrows(OptimisticLockingFailureException.class, () -> service.deleteProduct(id));
        }
    }

    @Nested
    @DisplayName("toggleActive(productId)")
    class ToggleActive {

        @Test
        @DisplayName("404 - unknown product: ProductNotFoundException, nothing saved or mapped")
        void notFound() {
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.empty());

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.toggleActive(id));

            assertEquals(id, exception.getProductId());
            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productMapper);
        }

        @ParameterizedTest(name = "isActive {0} -> {1}")
        @CsvSource({"true,false", "false,true"})
        @DisplayName("flips only the flag, saves and returns the mapped result")
        void flipsTheFlag(boolean before, boolean after) {
            String name = RandomData.productName();
            String slug = RandomData.token("slug");
            Product mug = product(name, slug, before);
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.of(mug));
            ProductResponse expected = stubSaveAndMap();

            ProductResponse result = service.toggleActive(id);

            assertSame(expected, result);
            assertEquals(after, mug.getIsActive());
            assertEquals(name, mug.getName());
            assertEquals(slug, mug.getSlug());
            assertNull(mug.getDeletedAt());
            verify(productRepository).save(mug);
        }

        @Test
        @DisplayName("toggling twice restores the original state")
        void togglingTwiceRestoresState() {
            Product mug = product(RandomData.productName(), RandomData.token("mug"), true);
            UUID id = UUID.randomUUID();
            when(productRepository.findById(id)).thenReturn(Optional.of(mug));
            stubSaveAndMap();

            service.toggleActive(id);
            service.toggleActive(id);

            assertTrue(mug.getIsActive());
            verify(productRepository, times(2)).save(mug);
        }
    }

    // -------------------------------------------------------------------------
    // Spring caching contract
    // -------------------------------------------------------------------------

    /** Verifies cache keys by category/pagination and eviction on writes. */
    @Nested
    @SpringJUnitConfig(Caching.CacheTestConfig.class)
    @DisplayName("caching")
    class Caching {

        private static final Pageable DEFAULT_PAGE = PageRequest.of(0, 20);
        private static final UUID CATEGORY_A = UUID.randomUUID();
        private static final UUID CATEGORY_B = UUID.randomUUID();
        private static final String CACHE_SOURCE =
                "com.artelier.api.catalog.service.ProductServiceTest$Caching#";

        @Configuration
        @EnableCaching
        static class CacheTestConfig {

            @Bean CacheManager cacheManager() {
                return new ConcurrentMapCacheManager("products");
            }

            @Bean CategoryRepository categoryRepository() {
                return mock(CategoryRepository.class);
            }

            @Bean ProductRepository productRepository() {
                return mock(ProductRepository.class);
            }

            @Bean ProductMapper productMapper() {
                return mock(ProductMapper.class);
            }

            @Bean ProductImageService productImageService() {
                return mock(ProductImageService.class);
            }

            @Bean ReviewService reviewService() {
                return mock(ReviewService.class);
            }

            @Bean ProductService productService(ProductImageService productImageService,
                                                CategoryRepository categoryRepository,
                                                ProductRepository productRepository,
                                                ProductMapper productMapper,
                                                ReviewService reviewService) {
                return new ProductServiceImpl(
                        productImageService,
                        categoryRepository,
                        productRepository,
                        productMapper,
                        reviewService
                );
            }
        }

        @Autowired private ProductService cachedService;
        @Autowired private ProductRepository cachedProductRepository;
        @Autowired private CategoryRepository cachedCategoryRepository;
        @Autowired private ProductMapper cachedProductMapper;
        @Autowired private ProductImageService cachedProductImageService;
        @Autowired private CacheManager cacheManager;

        @BeforeEach
        void resetState() {
            reset(cachedProductRepository, cachedCategoryRepository, cachedProductMapper, cachedProductImageService);
            Cache cache = cacheManager.getCache("products");
            if (cache != null) {
                cache.clear();
            }
            when(cachedProductRepository.findByIsActiveTrue(any(Pageable.class)))
                    .thenAnswer(inv -> Page.empty(inv.getArgument(0)));
            when(cachedProductRepository.findByCategoryIdAndIsActiveTrue(any(), any(Pageable.class)))
                    .thenAnswer(inv -> Page.empty(inv.getArgument(1)));
        }

        private int listingReads() {
            return (int) mockingDetails(cachedProductRepository).getInvocations().stream()
                    .filter(i -> i.getMethod().getName().equals("findByIsActiveTrue")
                            || i.getMethod().getName().equals("findByCategoryIdAndIsActiveTrue"))
                    .count();
        }

        private static Product sampleProduct() {
            String name = RandomData.productName();
            return Product.builder()
                    .id(UUID.randomUUID())
                    .name(name)
                    .slug(RandomData.token("slug"))
                    .price(RandomData.price())
                    .stockType(StockType.UNLIMITED)
                    .isActive(true)
                    .isCustomOrder(false)
                    .build();
        }

        private static ProductRequest sampleRequest() {
            return new ProductRequest(
                    CATEGORY_A,
                    RandomData.productName(),
                    RandomData.token("desc"),
                    RandomData.token("story"),
                    RandomData.price(),
                    StockType.UNLIMITED,
                    null,
                    false,
                    true,
                    null
            );
        }

        private void stubExistingProductAndCategory(UUID productId) {
            Category category = new Category();
            category.setId(CATEGORY_A);
            when(cachedCategoryRepository.findById(CATEGORY_A)).thenReturn(Optional.of(category));
            when(cachedProductRepository.findById(productId)).thenReturn(Optional.of(sampleProduct()));
            when(cachedProductRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        }

        private void assertListingIsEvictedBy(Runnable write) {
            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(null, DEFAULT_PAGE);
            assertEquals(1, listingReads(), "precondition: second identical read must hit cache");

            write.run();

            cachedService.getAllProducts(null, DEFAULT_PAGE);
            assertEquals(2, listingReads(), "write must invalidate the cached listing");
        }

        @SuppressWarnings("unused")
        static Stream<org.junit.jupiter.params.provider.Arguments> differentKeys() {
            List<Integer> pages = List.of(1, RandomData.intBetween(2, 4), 5);
            List<Integer> sizes = List.of(5, RandomData.intBetween(11, 19), 50);

            Stream<org.junit.jupiter.params.provider.Arguments> pageVariants = pages.stream()
                    .map(page -> arguments("page " + page, null, PageRequest.of(page, 20)));
            Stream<org.junit.jupiter.params.provider.Arguments> sizeVariants = sizes.stream()
                    .map(size -> arguments("size " + size, null, PageRequest.of(0, size)));
            Stream<org.junit.jupiter.params.provider.Arguments> sortAndCategoryVariants = Stream.of(
                    arguments("sort by price", null, PageRequest.of(0, 20, Sort.by("price"))),
                    arguments("sort by name DESC", null, PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "name"))),
                    arguments("category A filter", CATEGORY_A, PageRequest.of(0, 20))
            );

            return Stream.of(pageVariants, sizeVariants, sortAndCategoryVariants).flatMap(s -> s);
        }

        @Test
        @DisplayName("the same listing requested twice hits the database once")
        void sameListingIsCached() {
            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(null, DEFAULT_PAGE);

            assertEquals(1, listingReads());
        }

        @Test
        @DisplayName("the same category listing requested twice hits the database once")
        void sameCategoryListingIsCached() {
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);

            assertEquals(1, listingReads());
        }

        @ParameterizedTest(name = "{0} is cached separately")
        @MethodSource(CACHE_SOURCE + "differentKeys")
        @DisplayName("listings that differ in page, size, sort or category never share a cache entry")
        void differentKeysDoNotShareEntries(String label, UUID categoryId, Pageable pageable) {
            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(categoryId, pageable);

            assertEquals(2, listingReads());
        }

        @Test
        @DisplayName("two different categories never share a cache entry")
        void differentCategoriesDoNotShareEntries() {
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);
            cachedService.getAllProducts(CATEGORY_B, DEFAULT_PAGE);

            assertEquals(2, listingReads());
        }

        @Test
        @DisplayName("'no category' and a real category never share a cache entry")
        void noCategoryIsNotACategory() {
            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);
            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);

            assertEquals(2, listingReads());
        }

        @Test
        @DisplayName("the detail by id is never cached, so a toggle or delete is visible immediately")
        void detailByIdIsNotCached() {
            UUID id = UUID.randomUUID();
            when(cachedProductRepository.findById(id)).thenReturn(Optional.of(sampleProduct()));

            cachedService.getById(id);
            cachedService.getById(id);

            verify(cachedProductRepository, times(2)).findById(id);
        }

        @Test
        @DisplayName("createProduct invalidates the cached listing")
        void createEvicts() {
            Category category = new Category();
            category.setId(CATEGORY_A);
            when(cachedCategoryRepository.findById(CATEGORY_A)).thenReturn(Optional.of(category));
            when(cachedProductMapper.toEntity(any(ProductRequest.class), any(Category.class), anyString()))
                    .thenAnswer(inv -> sampleProduct());
            when(cachedProductRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

            assertListingIsEvictedBy(() -> cachedService.createProduct(sampleRequest(), null));
        }

        @Test
        @DisplayName("updateProduct invalidates the cached listing")
        void updateEvicts() {
            UUID productId = UUID.randomUUID();
            stubExistingProductAndCategory(productId);

            assertListingIsEvictedBy(() -> cachedService.updateProduct(productId, sampleRequest(), null));
        }

        @Test
        @DisplayName("deleteProduct invalidates the cached listing")
        void deleteEvicts() {
            UUID productId = UUID.randomUUID();
            stubExistingProductAndCategory(productId);

            assertListingIsEvictedBy(() -> cachedService.deleteProduct(productId));
        }

        @Test
        @DisplayName("toggleActive invalidates the cached listing")
        void toggleEvicts() {
            UUID productId = UUID.randomUUID();
            stubExistingProductAndCategory(productId);

            assertListingIsEvictedBy(() -> cachedService.toggleActive(productId));
        }

        @Test
        @DisplayName("a write invalidates EVERY cached listing, not only the first page")
        void writeEvictsAllEntries() {
            UUID productId = UUID.randomUUID();
            stubExistingProductAndCategory(productId);

            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);
            cachedService.getAllProducts(null, PageRequest.of(3, 5, Sort.by("price")));
            assertEquals(3, listingReads());

            cachedService.toggleActive(productId);

            cachedService.getAllProducts(null, DEFAULT_PAGE);
            cachedService.getAllProducts(CATEGORY_A, DEFAULT_PAGE);
            cachedService.getAllProducts(null, PageRequest.of(3, 5, Sort.by("price")));
            assertEquals(6, listingReads());
        }
    }

    // -------------------------------------------------------------------------
    // Random data & fixtures
    // -------------------------------------------------------------------------

    /** Controlled random value generator to avoid collisions across test runs. */
    private static final class RandomData {
        private static final List<String> CRAFT_NOUNS = List.of("Mug", "Vase", "Bowl", "Plate", "Pitcher");
        private static final List<String> CATEGORIES = List.of("Ceramics", "Textiles", "Stoneware", "Woodcraft");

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
            return noun + " " + intBetween(100, 999);
        }

        static String categoryName() {
            return CATEGORIES.get(rng().nextInt(CATEGORIES.size()));
        }

        static byte[] imageBytes() {
            byte[] bytes = new byte[intBetween(8, 32)];
            rng().nextBytes(bytes);
            return bytes;
        }

        static ReviewSummaryResponse reviewSummary() {
            double rating = Math.round(rng().nextDouble(1.0, 5.0) * 10.0) / 10.0;
            long count = intBetween(1, 500);
            return new ReviewSummaryResponse(rating, count);
        }
    }

    private static Category category(UUID id) {
        String name = RandomData.categoryName();
        Category category = new Category();
        category.setId(id);
        category.setName(name);
        category.setSlug(name.toLowerCase() + "-" + RandomData.intBetween(1, 99));
        return category;
    }

    private static Product product(String name, String slug, boolean active) {
        return Product.builder()
                .id(UUID.randomUUID())
                .name(name)
                .slug(slug)
                .description(RandomData.token("desc"))
                .story(RandomData.token("story"))
                .price(RandomData.price())
                .stockType(StockType.AVAILABLE)
                .stockQuantity(RandomData.intBetween(1, 25))
                .isCustomOrder(false)
                .isActive(active)
                .category(category(UUID.randomUUID()))
                .build();
    }

    private static ProductRequest request(UUID categoryId, String name, List<ProductImageRequest> images) {
        return new ProductRequest(
                categoryId,
                name,
                RandomData.token("desc"),
                RandomData.token("story"),
                RandomData.price(),
                StockType.AVAILABLE,
                RandomData.intBetween(1, 50),
                false,
                true,
                images
        );
    }

    private static ProductRequest request(UUID categoryId, String name, StockType type, Integer quantity) {
        return new ProductRequest(
                categoryId,
                name,
                RandomData.token("desc"),
                RandomData.token("story"),
                RandomData.price(),
                type,
                quantity,
                false,
                true,
                null
        );
    }

    private static ProductResponse response(String name) {
        return new ProductResponse(
                UUID.randomUUID(),
                null,
                name,
                name,
                null,
                null,
                RandomData.price(),
                StockType.AVAILABLE,
                RandomData.intBetween(1, 20),
                false,
                true,
                Instant.now(),
                List.of()
        );
    }

    private static MultipartFile file(String name) {
        return new MockMultipartFile("images", name + ".png", "image/png", RandomData.imageBytes());
    }

    private static Specification<Product> anySpec() {
        return ArgumentMatchers.any();
    }

    private static void expectBadRequest(Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    private Category stubCategory(UUID id) {
        Category category = category(id);
        lenient().when(categoryRepository.findById(id)).thenReturn(Optional.of(category));
        return category;
    }

    private ProductResponse stubSaveAndMap() {
        lenient().when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        ProductResponse expected = response(RandomData.token("saved"));
        lenient().when(productMapper.toResponse(any(Product.class))).thenReturn(expected);
        return expected;
    }

    private Product stubToEntity() {
        String name = RandomData.productName();
        Product entity = product(name, name.toLowerCase().replace(' ', '-'), true);
        lenient().when(productMapper.toEntity(any(ProductRequest.class), any(Category.class), anyString()))
                .thenReturn(entity);
        return entity;
    }

    private void assertNothingSavedOrDelegated() {
        verify(productRepository, never()).save(any(Product.class));
        verifyNoInteractions(productImageService, productMapper);
    }

    // -------------------------------------------------------------------------
    // Parameterized providers
    // -------------------------------------------------------------------------

    @SuppressWarnings("unused")
    static Stream<org.junit.jupiter.params.provider.Arguments> sanitizationCases() {
        Sort name = Sort.by("name");
        int randomPage = RandomData.intBetween(1, 12);
        int randomSize = RandomData.intBetween(2, 50);
        return Stream.of(
                arguments("size above 100 is clamped to 100",
                        PageRequest.of(2, 1000, name), PageRequest.of(2, 100, name)),
                arguments("size 101 is clamped to 100",
                        PageRequest.of(0, 101, name), PageRequest.of(0, 100, name)),
                arguments("size 100 is kept",
                        PageRequest.of(0, 100, name), PageRequest.of(0, 100, name)),
                arguments("page number is preserved",
                        PageRequest.of(randomPage, randomSize, name), PageRequest.of(randomPage, randomSize, name)),
                arguments("unsorted request gets the default sort (newest first)",
                        PageRequest.of(0, 20), PageRequest.of(0, 20, DEFAULT_SORT)),
                arguments("sort by name is allowed",
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "name")),
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "name"))),
                arguments("sort by price is allowed",
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "price")),
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "price"))),
                arguments("sort by createdAt is allowed",
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "createdAt")),
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "createdAt"))),
                arguments("sorting by an unknown property falls back to the default",
                        PageRequest.of(0, 20, Sort.by("password")), PageRequest.of(0, 20, DEFAULT_SORT)),
                arguments("sorting by deletedAt (internal column) is not allowed",
                        PageRequest.of(0, 20, Sort.by("deletedAt")), PageRequest.of(0, 20, DEFAULT_SORT)),
                arguments("sorting through an association is not allowed",
                        PageRequest.of(0, 20, Sort.by("category.name")), PageRequest.of(0, 20, DEFAULT_SORT)),
                arguments("disallowed sort properties are dropped, allowed ones are kept",
                        PageRequest.of(0, 20, Sort.by("password").and(Sort.by(Sort.Direction.DESC, "price"))),
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "price")))
        );
    }

    @SuppressWarnings("unused")
    static IntStream allowedPageSizes() {
        return IntStream.of(1, RandomData.intBetween(2, 20), 50, MAX_PAGE_SIZE);
    }

    @SuppressWarnings("unused")
    static IntStream oversizedPageSizes() {
        return IntStream.of(101, RandomData.intBetween(120, 400), 2000, Integer.MAX_VALUE);
    }

    @SuppressWarnings("unused")
    static Stream<Arguments> allowedSorts() {
        List<String> properties = List.of("name", "price", "createdAt");
        return properties.stream()
                .flatMap(property -> Stream.of(
                        Arguments.arguments(property, Sort.Direction.ASC),
                        Arguments.arguments(property, Sort.Direction.DESC)
                ));
    }
}
