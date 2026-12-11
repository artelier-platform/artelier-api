package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.exception.CategoryNotFoundException;
import com.artelier.api.catalog.exception.ProductNotFoundException;
import com.artelier.api.catalog.mapper.ProductMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.ProductServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.NullArgumentException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Orchestration tests for ProductServiceImpl. Image rules (upload, primary, ordering, cleanup)
 * belong to ProductImageService and the field mapping/slug generation to ProductMapper/SlugUtils,
 * so here those collaborators are mocked and only the delegation is verified.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProductService")
class ProductServiceTest {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");
    private static final String SOURCE = "com.artelier.api.catalog.service.ProductServiceTest#";

    @Mock
    private ProductImageService productImageService;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductMapper productMapper;

    private ProductServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProductServiceImpl(productImageService, categoryRepository, productRepository, productMapper);
    }

    private static Category category(UUID id) {
        Category category = new Category();
        category.setId(id);
        category.setName("Ceramics");
        category.setSlug("ceramics");
        return category;
    }

    private static Product product(String name, String slug, boolean active) {
        return Product.builder()
                .id(UUID.randomUUID())
                .name(name)
                .slug(slug)
                .description("old description")
                .story("old story")
                .price(new BigDecimal("10.00"))
                .stockType(StockType.AVAILABLE)
                .stockQuantity(3)
                .isCustomOrder(false)
                .isActive(active)
                .category(category(UUID.randomUUID()))
                .build();
    }

    private static ProductRequest request(UUID categoryId, String name, List<ProductImageRequest> images) {
        return new ProductRequest(categoryId, name, "Description", "Story",
                new BigDecimal("49.99"), StockType.AVAILABLE, 10, false, true, images);
    }

    private static ProductRequest request(UUID categoryId, String name, StockType type, Integer quantity) {
        return new ProductRequest(categoryId, name, "Description", "Story",
                new BigDecimal("49.99"), type, quantity, false, true, null);
    }

    private static ProductResponse response(String name) {
        return new ProductResponse(UUID.randomUUID(), null, name, name, null, null,
                BigDecimal.TEN, StockType.AVAILABLE, 1, false, true, Instant.now(), List.of());
    }

    private static MultipartFile file(String name) {
        return new MockMultipartFile("images", name + ".png", "image/png", new byte[]{1, 2, 3});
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
        ProductResponse expected = response("saved");
        lenient().when(productMapper.toResponse(any(Product.class))).thenReturn(expected);
        return expected;
    }

    private Product stubToEntity() {
        Product entity = product("Mug", "mug", true);
        lenient().when(productMapper.toEntity(any(ProductRequest.class), any(Category.class), anyString()))
                .thenReturn(entity);
        return entity;
    }

    private void assertNothingSavedOrDelegated() {
        verify(productRepository, never()).save(any(Product.class));
        verifyNoInteractions(productImageService, productMapper);
    }

    @SuppressWarnings("unused")
    static Stream<Arguments> sanitizationCases() {
        Sort name = Sort.by("name");
        return Stream.of(
                arguments("size above 100 is clamped to 100",
                        PageRequest.of(2, 1000, name), PageRequest.of(2, 100, name)),
                arguments("size 101 is clamped to 100",
                        PageRequest.of(0, 101, name), PageRequest.of(0, 100, name)),
                arguments("size 100 is kept",
                        PageRequest.of(0, 100, name), PageRequest.of(0, 100, name)),
                arguments("page number is preserved",
                        PageRequest.of(7, 5, name), PageRequest.of(7, 5, name)),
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

    @Nested
    @DisplayName("getAllProducts(categoryId, pageable)")
    class GetAllProducts {

        private final Pageable requested = PageRequest.of(1, 5, Sort.by("name"));

        @Test
        @DisplayName("lists ONLY active products, maps each one and keeps the paging data")
        void listsActiveProducts() {
            Product a = product("A", "a", true);
            Product b = product("B", "b", true);
            ProductResponse responseA = response("a");
            ProductResponse responseB = response("b");
            when(productRepository.findByIsActiveTrue(any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(a, b), requested, 12));
            when(productMapper.toResponse(a)).thenReturn(responseA);
            when(productMapper.toResponse(b)).thenReturn(responseB);

            Page<ProductResponse> result = service.getAllProducts(null, requested);

            assertEquals(List.of(responseA, responseB), result.getContent());
            assertEquals(12L, result.getTotalElements());
            assertEquals(1, result.getNumber());
            assertEquals(5, result.getSize());
            verify(productRepository, never()).findAll(any(Pageable.class));
            verify(productRepository, never()).findByCategoryIdAndIsActiveTrue(any(), any(Pageable.class));
        }

        @Test
        @DisplayName("with categoryId it lists ONLY the active products of that category")
        void listsActiveProductsOfCategory() {
            UUID categoryId = UUID.randomUUID();
            Product a = product("A", "a", true);
            ProductResponse responseA = response("a");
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
            assertEquals(PageRequest.of(0, 100, DEFAULT_SORT), captor.getValue());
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
            Product broken = product("Broken", "broken", true);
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
            Product mug = product("Mug", "mug", true);
            ProductResponse expected = response("mug");
            when(productRepository.findById(mug.getId())).thenReturn(Optional.of(mug));
            when(productMapper.toResponse(mug)).thenReturn(expected);

            assertSame(expected, service.getById(mug.getId()));
        }

        @Test
        @DisplayName("404 – an INACTIVE product is not visible in the public catalog")
        void inactiveProductIsHidden() {
            Product hidden = product("Hidden", "hidden", false);
            when(productRepository.findById(hidden.getId())).thenReturn(Optional.of(hidden));

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.getById(hidden.getId()));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("404 – unknown id: ProductNotFoundException carrying the id, mapper never called")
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
    @DisplayName("createProduct(request, images)")
    class CreateProduct {

        @Test
        @DisplayName("404 – unknown category: CategoryNotFoundException, nothing saved, mapped or attached")
        void categoryNotFound() {
            UUID categoryId = UUID.randomUUID();
            ProductRequest request = request(categoryId, "Mug", null);
            List<MultipartFile> files = List.of(file("a"));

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
            List<MultipartFile> files = List.of(file("a"));
            ProductRequest request = request(categoryId, "Handmade Mug", metadata);

            ProductResponse result = service.createProduct(request, files);

            assertSame(expected, result);
            verify(productMapper).toEntity(eq(request), eq(category), eq("handmade-mug"));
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

            service.createProduct(request(categoryId, "Mug", null), null);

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
            ProductRequest request = request(categoryId, "Mug", null);
            List<MultipartFile> files = List.of(file("a"));

            expectBadRequest(() -> service.createProduct(request, files));

            verify(productRepository, never()).save(any(Product.class));
            verify(productMapper, never()).toResponse(any(Product.class));
        }

        @Test
        @DisplayName("saving fails after the images were attached: the uploaded assets are deleted and the error propagated")
        void saveFailureCleansUploadedAssets() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            Product entity = stubToEntity();
            when(productRepository.save(entity)).thenThrow(new DataAccessResourceFailureException("db down"));
            ProductRequest request = request(categoryId, "Mug", null);

            assertThrows(DataAccessResourceFailureException.class,
                    () -> service.createProduct(request, List.of(file("a"))));

            verify(productImageService).deleteAssets(entity.getImages());
            verify(productMapper, never()).toResponse(any(Product.class));
        }
    }

    @Nested
    @DisplayName("stock rules (mirror of chk_stock_quantity)")
    class StockRules {

        private final UUID productId = UUID.randomUUID();
        private final UUID categoryId = UUID.randomUUID();
        private Product existing;

        @BeforeEach
        void setUpExisting() {
            existing = product("Old name", "old-name", true);
            lenient().when(productRepository.findById(productId)).thenReturn(Optional.of(existing));
            stubCategory(categoryId);
            stubSaveAndMap();
            stubToEntity();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "UNLIMITED,0", "MADE_TO_ORDER,5"},
                nullValues = "NULL")
        @DisplayName("400 on create – combinations the database would reject must never reach it")
        void invalidCombinationOnCreate(StockType type, Integer quantity) {
            ProductRequest request = request(categoryId, "Mug", type, quantity);

            expectBadRequest(() -> service.createProduct(request, List.of(file("a"))));

            assertNothingSavedOrDelegated();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "UNLIMITED,0", "MADE_TO_ORDER,5"},
                nullValues = "NULL")
        @DisplayName("400 on update – same rule, and nothing is saved or touched")
        void invalidCombinationOnUpdate(StockType type, Integer quantity) {
            ProductRequest request = request(categoryId, "New", type, quantity);

            expectBadRequest(() -> service.updateProduct(productId, request, List.of(file("a"))));

            assertNothingSavedOrDelegated();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,0", "AVAILABLE,10", "UNLIMITED,NULL", "MADE_TO_ORDER,NULL"}, nullValues = "NULL")
        @DisplayName("valid combinations reach the repository")
        void validCombinations(StockType type, Integer quantity) {
            service.createProduct(request(categoryId, "Mug", type, quantity), null);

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
        void setUpExisting() {
            existing = product("Old name", "old-name", true);
            lenient().when(productRepository.findById(productId)).thenReturn(Optional.of(existing));
        }

        @Test
        @DisplayName("404 – unknown product: ProductNotFoundException carrying the id, nothing saved or delegated")
        void productNotFound() {
            UUID unknown = UUID.randomUUID();
            when(productRepository.findById(unknown)).thenReturn(Optional.empty());
            ProductRequest request = request(categoryId, "New", null);
            List<MultipartFile> files = List.of(file("a"));

            ProductNotFoundException exception = assertThrows(ProductNotFoundException.class,
                    () -> service.updateProduct(unknown, request, files));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(unknown, exception.getProductId());
            assertNothingSavedOrDelegated();
        }

        @Test
        @DisplayName("404 – unknown category: CategoryNotFoundException, nothing saved or delegated")
        void categoryNotFound() {
            ProductRequest request = request(categoryId, "New name", null);
            List<MultipartFile> files = List.of(file("new"));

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

            service.updateProduct(productId, request(categoryId, "Mug", null), files);

            verify(productImageService, never()).replaceImages(any(), any(), any());
        }

        @Test
        @DisplayName("with files: images are replaced BEFORE the entity is updated and saved")
        void replacesImages() {
            stubCategory(categoryId);
            stubSaveAndMap();
            List<ProductImageRequest> metadata = List.of(new ProductImageRequest(true, 2));
            List<MultipartFile> files = List.of(file("new"));
            ProductRequest request = request(categoryId, "Mug", metadata);

            service.updateProduct(productId, request, files);

            InOrder order = inOrder(productImageService, productMapper, productRepository);
            order.verify(productImageService).replaceImages(existing, files, metadata);
            order.verify(productMapper).updateEntity(eq(request), any(Category.class), anyString(), eq(existing));
            order.verify(productRepository).save(existing);
        }

        @Test
        @DisplayName("an image failure while replacing is propagated and nothing is saved")
        void imageFailureStopsBeforeSaving() {
            stubCategory(categoryId);
            when(productImageService.replaceImages(eq(existing), any(), any()))
                    .thenThrow(ArtelierException.badRequest("invalid image"));
            ProductRequest request = request(categoryId, "Mug", null);
            List<MultipartFile> files = List.of(file("bad"));

            expectBadRequest(() -> service.updateProduct(productId, request, files));

            verify(productRepository, never()).save(any(Product.class));
            verify(productMapper, never()).toResponse(any(Product.class));
        }

        @Test
        @DisplayName("a failure while saving is propagated and the response is never mapped")
        void saveFailure() {
            stubCategory(categoryId);
            when(productRepository.save(existing)).thenThrow(new OptimisticLockingFailureException("stale"));
            ProductRequest request = request(categoryId, "Mug", null);

            assertThrows(OptimisticLockingFailureException.class,
                    () -> service.updateProduct(productId, request, null));

            verify(productMapper, never()).toResponse(any(Product.class));
        }
    }

    @Nested
    @DisplayName("deleteProduct(productId)")
    class DeleteProduct {

        @Test
        @DisplayName("404 – unknown (or already soft-deleted) product: ProductNotFoundException, nothing saved")
        void notFound() {
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.empty());

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.deleteProduct(productId));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(productId, exception.getProductId());
            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productImageService);
        }

        @Test
        @DisplayName("soft delete: stamps deletedAt with the current instant and saves; never a physical delete")
        void softDeletes() {
            Product mug = product("Mug", "mug", true);
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));
            Instant before = Instant.now();

            service.deleteProduct(productId);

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
            Product mug = product("Mug", "mug", true);
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));

            service.deleteProduct(productId);

            verify(productImageService).deleteAssets(mug.getImages());
        }

        @Test
        @DisplayName("a failure while saving is propagated")
        void saveFailure() {
            Product mug = product("Mug", "mug", true);
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));
            when(productRepository.save(mug)).thenThrow(new OptimisticLockingFailureException("stale"));

            assertThrows(OptimisticLockingFailureException.class, () -> service.deleteProduct(productId));
        }
    }

    @Nested
    @DisplayName("toggleActive(productId)")
    class ToggleActive {

        @Test
        @DisplayName("404 – unknown product: ProductNotFoundException, nothing saved or mapped")
        void notFound() {
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.empty());

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.toggleActive(productId));

            assertEquals(productId, exception.getProductId());
            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productMapper);
        }

        @ParameterizedTest(name = "isActive {0} -> {1}")
        @CsvSource({"true,false", "false,true"})
        @DisplayName("flips only the flag, saves and returns the mapped result")
        void flipsTheFlag(boolean before, boolean after) {
            Product mug = product("Mug", "mug", before);
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));
            ProductResponse expected = stubSaveAndMap();

            ProductResponse result = service.toggleActive(productId);

            assertSame(expected, result);
            assertEquals(after, mug.getIsActive());
            assertEquals("Mug", mug.getName());
            assertEquals("mug", mug.getSlug());
            assertNull(mug.getDeletedAt());
            verify(productRepository).save(mug);
        }

        @Test
        @DisplayName("toggling twice restores the original state")
        void togglingTwiceRestoresState() {
            Product mug = product("Mug", "mug", true);
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));
            stubSaveAndMap();

            service.toggleActive(productId);
            service.toggleActive(productId);

            assertTrue(mug.getIsActive());
            verify(productRepository, times(2)).save(mug);
        }

        @Test
        @DisplayName("a failure while saving is propagated and the mapper is never called")
        void saveFailure() {
            Product mug = product("Mug", "mug", true);
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));
            when(productRepository.save(mug)).thenThrow(new OptimisticLockingFailureException("stale"));

            assertThrows(OptimisticLockingFailureException.class, () -> service.toggleActive(productId));
            verifyNoInteractions(productMapper);
        }
    }
}