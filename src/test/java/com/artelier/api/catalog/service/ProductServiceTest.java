package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.entity.ProductImage;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.exception.CategoryNotFoundException;
import com.artelier.api.catalog.exception.ProductNotFoundException;
import com.artelier.api.catalog.mapper.ProductMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.ProductServiceImpl;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.exception.CloudinaryUploadException;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import com.artelier.api.shared.exception.ArtelierException;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Specification of {@link ProductServiceImpl}.
 *
 * <p>These tests describe what the catalog MUST do according to the database schema (V3),
 * the Javadoc of the service contract and the public OpenAPI documentation. They are written
 * for TDD: where the implementation does not yet honour the contract, the test is red on purpose.</p>
 *
 * <p>Repositories, mapper and Cloudinary are mocked. Stubs are lenient on purpose: a test pins
 * the OUTCOME (what is saved, uploaded, deleted, thrown), not the order in which the
 * implementation happens to call its collaborators.</p>
 *
 * <p>Repository methods assumed by this spec (add them to {@code ProductRepository}):
 * {@code Page<Product> findByIsActiveTrue(Pageable)} and
 * {@code Page<Product> findByCategoryIdAndIsActiveTrue(UUID, Pageable)}.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProductService")
class ProductServiceTest {

    private static final String IMAGE = CloudinaryService.RESOURCE_IMAGE;
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");
    private static final String SOURCE = "com.artelier.api.catalog.service.ProductServiceTest#";

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductMapper productMapper;

    @Mock
    private CloudinaryService cloudinaryService;

    private ProductServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProductServiceImpl(categoryRepository, productRepository, productMapper, cloudinaryService);
    }

    // ================================================================== fixtures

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

    private static ProductImage image(Product owner, String cloudinaryId, boolean primary, int sortOrder) {
        ProductImage image = new ProductImage();
        image.setUrl("https://res.cloudinary.com/artelier/image/upload/" + cloudinaryId + ".png");
        image.setCloudinaryId(cloudinaryId);
        image.setIsPrimary(primary);
        image.setSortOrder(sortOrder);
        image.setProduct(owner);
        return image;
    }

    private static ProductImageRequest meta(Boolean primary, Integer sortOrder) {
        return new ProductImageRequest(primary, sortOrder);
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

    private static byte[] pngBytes() {
        return new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 0, 0, 0, 0};
    }

    /** A REAL image as far as ImageValidator is concerned. */
    private static MultipartFile file(String name) {
        return new MockMultipartFile("images", name + ".png", "image/png", pngBytes());
    }

    private static String publicId(String name) {
        return "artelier/products/" + name;
    }

    private static CloudinaryUploadResponse uploaded(String publicId) {
        CloudinaryUploadResponse uploaded = new CloudinaryUploadResponse();
        uploaded.setPublicId(publicId);
        uploaded.setSecureUrl("https://res.cloudinary.com/artelier/image/upload/" + publicId + ".png");
        return uploaded;
    }

    static Stream<MultipartFile> invalidImages() {
        return Stream.of(
                new MockMultipartFile("images", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("images", "empty.png", "image/png", new byte[0]),
                new MockMultipartFile("images", "fake.png", "image/png", new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}),
                new MockMultipartFile("images", "vector.svg", "image/svg+xml",
                        "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8))
        );
    }

    static Stream<Arguments> slugCases() {
        return Stream.of(
                arguments("Handmade Ceramic Mug", "handmade-ceramic-mug"),
                arguments("Vase 2000", "vase-2000"),
                arguments("UPPER lower MiXeD", "upper-lower-mixed"),
                arguments("Mug    Azul", "mug-azul"),
                arguments("tabs\tand\nnewlines", "tabs-and-newlines"),
                arguments("Taza (50% off)!", "taza-50-off"),
                arguments("blue-mug", "blue-mug"),
                arguments("Cer\u00e1mica Artesanal", "ceramica-artesanal"),
                arguments("Ni\u00f1o Feliz", "nino-feliz"),
                arguments("Caf\u00e9 \u00d1and\u00fa", "cafe-nandu"),
                arguments("  Mug Azul  ", "mug-azul"),
                arguments("Mug - Azul", "mug-azul"),
                arguments("--Mug--", "mug")
        );
    }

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

    // ------------------------------------------------------------------ stubs & assertions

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

    /** Every upload succeeds; the public id is derived from the file name. */
    private void stubUploads() {
        lenient().when(cloudinaryService.upload(any(MultipartFile.class))).thenAnswer(inv -> {
            String original = ((MultipartFile) inv.getArgument(0)).getOriginalFilename();
            return uploaded(publicId(original.substring(0, original.lastIndexOf('.'))));
        });
    }

    private void stubUploadFailure(MultipartFile file) {
        lenient().doThrow(new CloudinaryUploadException("cloudinary down", new RuntimeException("boom")))
                .when(cloudinaryService).upload(file);
    }

    private Product savedProduct() {
        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        return captor.getValue();
    }

    private Product createAndCapture(String name) {
        UUID categoryId = UUID.randomUUID();
        stubCategory(categoryId);
        stubSaveAndMap();
        service.createProduct(request(categoryId, name, null), null);
        return savedProduct();
    }

    private static List<Boolean> primaries(Product product) {
        return product.getImages().stream().map(ProductImage::getIsPrimary).toList();
    }

    private static List<Integer> sortOrders(Product product) {
        return product.getImages().stream().map(ProductImage::getSortOrder).toList();
    }

    private static ArtelierException assertBadRequest(Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        return exception;
    }

    private void assertNothingSavedOrUploaded() {
        verify(productRepository, never()).save(any(Product.class));
        verifyNoInteractions(cloudinaryService, productMapper);
    }

    // ================================================================== getAllProducts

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

            Page<ProductResponse> result = service.getAllProducts(null, requested);

            assertTrue(result.isEmpty());
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("a repository failure is propagated untouched")
        void repositoryFailure() {
            when(productRepository.findByIsActiveTrue(any(Pageable.class)))
                    .thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrows(DataAccessResourceFailureException.class, () -> service.getAllProducts(null, requested));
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

    // ================================================================== getBySlug

    @Nested
    @DisplayName("getBySlug(slug)")
    class GetBySlug {

        @Test
        @DisplayName("returns the mapped product when the slug belongs to an active product")
        void found() {
            Product mug = product("Mug", "mug", true);
            ProductResponse expected = response("mug");
            when(productRepository.findBySlug("mug")).thenReturn(Optional.of(mug));
            when(productMapper.toResponse(mug)).thenReturn(expected);

            assertSame(expected, service.getBySlug("mug"));
        }

        @Test
        @DisplayName("404 – an INACTIVE product is not visible in the public catalog")
        void inactiveProductIsHidden() {
            Product hidden = product("Hidden", "hidden", false);
            when(productRepository.findBySlug("hidden")).thenReturn(Optional.of(hidden));

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.getBySlug("hidden"));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals("hidden", exception.getSlug());
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("404 – unknown slug: ProductNotFoundException carrying the slug, mapper never called")
        void unknownSlug() {
            when(productRepository.findBySlug("ghost")).thenReturn(Optional.empty());

            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.getBySlug("ghost"));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals("ghost", exception.getSlug());
            assertNull(exception.getProductId());
            verifyNoInteractions(productMapper);
        }

        @ParameterizedTest(name = "slug [{0}] -> 404 without querying the database")
        @NullAndEmptySource
        @ValueSource(strings = {" ", "   \t"})
        @DisplayName("404 – null or blank slugs never reach the repository")
        void blankSlug(String slug) {
            ProductNotFoundException exception =
                    assertThrows(ProductNotFoundException.class, () -> service.getBySlug(slug));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            verifyNoInteractions(productRepository, productMapper);
        }
    }

    // ================================================================== createProduct

    @Nested
    @DisplayName("createProduct(request, images)")
    class CreateProduct {

        @Test
        @DisplayName("404 – unknown category: CategoryNotFoundException, nothing saved, mapped or uploaded")
        void categoryNotFound() {
            UUID categoryId = UUID.randomUUID();
            List<MultipartFile> files = List.of(file("a"));

            CategoryNotFoundException exception = assertThrows(CategoryNotFoundException.class,
                    () -> service.createProduct(request(categoryId, "Mug", null), files));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(categoryId, exception.getCategoryId());
            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("builds a NEW product from the request, saves it and maps the SAVED entity")
        void createsProduct() {
            UUID categoryId = UUID.randomUUID();
            Category category = stubCategory(categoryId);
            Product persisted = product("Handmade Mug", "handmade-mug", true);
            ProductResponse expected = response("handmade-mug");
            when(productRepository.save(any(Product.class))).thenReturn(persisted);
            when(productMapper.toResponse(persisted)).thenReturn(expected);

            ProductResponse result = service.createProduct(
                    new ProductRequest(categoryId, "Handmade Mug", "A mug", "Crafted by hand",
                            new BigDecimal("49.99"), StockType.AVAILABLE, 7, true, false, null),
                    null);

            assertSame(expected, result);
            Product saved = savedProduct();
            assertNull(saved.getId());
            assertNull(saved.getDeletedAt());
            assertEquals("Handmade Mug", saved.getName());
            assertEquals("handmade-mug", saved.getSlug());
            assertEquals("A mug", saved.getDescription());
            assertEquals("Crafted by hand", saved.getStory());
            assertEquals(new BigDecimal("49.99"), saved.getPrice());
            assertEquals(StockType.AVAILABLE, saved.getStockType());
            assertEquals(7, saved.getStockQuantity());
            assertTrue(saved.getIsCustomOrder());
            assertFalse(saved.getIsActive());
            assertSame(category, saved.getCategory());
            assertTrue(saved.getImages().isEmpty());
            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("optional description and story stay null")
        void optionalFieldsStayNull() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();

            service.createProduct(
                    new ProductRequest(categoryId, "Mug", null, null, new BigDecimal("1.00"),
                            StockType.UNLIMITED, null, false, true, null),
                    null);

            Product saved = savedProduct();
            assertNull(saved.getDescription());
            assertNull(saved.getStory());
            assertNull(saved.getStockQuantity());
        }

        @ParameterizedTest(name = "files = {0}")
        @NullAndEmptySource
        @DisplayName("without files nothing is uploaded and the product has no images (metadata is ignored)")
        void withoutFiles(List<MultipartFile> files) {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();

            service.createProduct(request(categoryId, "Mug", List.of(meta(true, 0), meta(false, 1))), files);

            assertTrue(savedProduct().getImages().isEmpty());
            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("uploads every file in order and applies its metadata by index")
        void appliesMetadataByIndex() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            MultipartFile first = file("first");
            MultipartFile second = file("second");

            service.createProduct(request(categoryId, "Mug", List.of(meta(false, 7), meta(true, 3))),
                    List.of(first, second));

            Product saved = savedProduct();
            assertEquals(2, saved.getImages().size());

            ProductImage firstImage = saved.getImages().get(0);
            assertEquals(publicId("first"), firstImage.getCloudinaryId());
            assertEquals("https://res.cloudinary.com/artelier/image/upload/" + publicId("first") + ".png",
                    firstImage.getUrl());
            assertFalse(firstImage.getIsPrimary());
            assertEquals(7, firstImage.getSortOrder());
            assertSame(saved, firstImage.getProduct());

            ProductImage secondImage = saved.getImages().get(1);
            assertEquals(publicId("second"), secondImage.getCloudinaryId());
            assertTrue(secondImage.getIsPrimary());
            assertEquals(3, secondImage.getSortOrder());
            assertSame(saved, secondImage.getProduct());

            InOrder order = inOrder(cloudinaryService);
            order.verify(cloudinaryService).upload(first);
            order.verify(cloudinaryService).upload(second);
        }

        @Test
        @DisplayName("without metadata: the first image is the primary one and sortOrder is the index")
        void defaultsWithoutMetadata() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.createProduct(request(categoryId, "Mug", null), List.of(file("a"), file("b"), file("c")));

            Product saved = savedProduct();
            assertEquals(List.of(true, false, false), primaries(saved));
            assertEquals(List.of(0, 1, 2), sortOrders(saved));
        }

        @Test
        @DisplayName("an empty metadata list behaves like missing metadata")
        void defaultsWithEmptyMetadata() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.createProduct(request(categoryId, "Mug", List.of()), List.of(file("a"), file("b")));

            Product saved = savedProduct();
            assertEquals(List.of(true, false), primaries(saved));
            assertEquals(List.of(0, 1), sortOrders(saved));
        }

        @Test
        @DisplayName("metadata shorter than the files: uncovered files get sortOrder = index and are not primary")
        void metadataShorterThanFiles() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.createProduct(request(categoryId, "Mug", List.of(meta(true, 5))),
                    List.of(file("a"), file("b"), file("c")));

            Product saved = savedProduct();
            assertEquals(List.of(true, false, false), primaries(saved));
            assertEquals(List.of(5, 1, 2), sortOrders(saved));
        }

        @Test
        @DisplayName("metadata longer than the files: the extra entries are ignored")
        void metadataLongerThanFiles() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.createProduct(request(categoryId, "Mug", List.of(meta(true, 0), meta(false, 1), meta(false, 2))),
                    List.of(file("only")));

            assertEquals(1, savedProduct().getImages().size());
            verify(cloudinaryService, times(1)).upload(any(MultipartFile.class));
        }

        @Test
        @DisplayName("images but NONE flagged primary: the first image is promoted (a product always has a cover)")
        void promotesFirstImageWhenNoneIsPrimary() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.createProduct(request(categoryId, "Mug", List.of(meta(false, 0), meta(false, 1))),
                    List.of(file("a"), file("b")));

            assertEquals(List.of(true, false), primaries(savedProduct()));
        }

        @Test
        @DisplayName("a metadata entry with null isPrimary counts as not primary")
        void nullIsPrimaryCountsAsFalse() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.createProduct(request(categoryId, "Mug", List.of(meta(null, null), meta(true, 4))),
                    List.of(file("a"), file("b")));

            Product saved = savedProduct();
            assertEquals(List.of(false, true), primaries(saved));
            assertEquals(List.of(0, 4), sortOrders(saved));
        }

        @Test
        @DisplayName("more than one primary image violates the single-primary rule of the DB: 400 before any upload")
        void multiplePrimariesAreRejected() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            List<MultipartFile> files = List.of(file("a"), file("b"));

            assertBadRequest(() -> service.createProduct(
                    request(categoryId, "Mug", List.of(meta(true, 0), meta(true, 1))), files));

            assertNothingSavedOrUploaded();
        }

        @ParameterizedTest(name = "invalid file #{index}")
        @MethodSource(SOURCE + "invalidImages")
        @DisplayName("an invalid image anywhere in the list: 400 and NOT A SINGLE file is uploaded (no orphan assets)")
        void invalidImageRejectsEverythingBeforeUploading(MultipartFile invalid) {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            List<MultipartFile> files = List.of(file("good"), invalid);

            assertBadRequest(() -> service.createProduct(request(categoryId, "Mug", null), files));

            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("Cloudinary fails on the 2nd of 3 files: error propagated, 3rd not uploaded, 1st cleaned up, nothing saved")
        void cloudinaryFailsMidway() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            MultipartFile a = file("a");
            MultipartFile b = file("b");
            MultipartFile c = file("c");
            stubUploadFailure(b);

            assertThrows(CloudinaryUploadException.class,
                    () -> service.createProduct(request(categoryId, "Mug", null), List.of(a, b, c)));

            verify(cloudinaryService, never()).upload(c);
            verify(cloudinaryService).delete(publicId("a"), IMAGE);
            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("saving fails after the uploads: every uploaded asset is deleted from Cloudinary and the error is propagated")
        void saveFailureCleansUploadedAssets() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubUploads();
            lenient().when(productRepository.save(any(Product.class)))
                    .thenThrow(new DataAccessResourceFailureException("db down"));
            List<MultipartFile> files = List.of(file("a"), file("b"));

            assertThrows(DataAccessResourceFailureException.class,
                    () -> service.createProduct(request(categoryId, "Mug", null), files));

            verify(cloudinaryService).delete(publicId("a"), IMAGE);
            verify(cloudinaryService).delete(publicId("b"), IMAGE);
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("a failure while saving without images is propagated and the mapper is never called")
        void saveFailureWithoutImages() {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            lenient().when(productRepository.save(any(Product.class)))
                    .thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrows(DataAccessResourceFailureException.class,
                    () -> service.createProduct(request(categoryId, "Mug", null), null));

            verifyNoInteractions(productMapper);
        }
    }

    // ================================================================== slug generation

    @Nested
    @DisplayName("slug generation")
    class SlugGeneration {

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @MethodSource(SOURCE + "slugCases")
        @DisplayName("lowercase, accents transliterated, symbols removed, whitespace/hyphen runs collapsed, no edge hyphens")
        void normalizesName(String name, String expectedSlug) {
            assertEquals(expectedSlug, createAndCapture(name).getSlug());
        }

        @ParameterizedTest(name = "name [{0}] cannot produce a slug")
        @ValueSource(strings = {"!!!", "@#$%", "   ", "---", "\u6771\u4eac"})
        @DisplayName("400 – a name that leaves an empty slug is rejected (slug is NOT NULL and UNIQUE)")
        void nameWithoutSluggableCharactersIsRejected(String name) {
            UUID categoryId = UUID.randomUUID();
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            List<MultipartFile> files = List.of(file("a"));

            assertBadRequest(() -> service.createProduct(request(categoryId, name, null), files));

            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("when the slug is taken it appends -1")
        void singleCollision() {
            lenient().when(productRepository.existsBySlug("mug")).thenReturn(true);

            assertEquals("mug-1", createAndCapture("Mug").getSlug());
        }

        @Test
        @DisplayName("when several suffixed slugs are taken it keeps counting until one is free")
        void manyCollisions() {
            Set<String> taken = Set.of("mug", "mug-1", "mug-2", "mug-3", "mug-4");
            lenient().when(productRepository.existsBySlug(anyString()))
                    .thenAnswer(inv -> taken.contains(inv.<String>getArgument(0)));

            assertEquals("mug-5", createAndCapture("Mug").getSlug());
        }
    }

    // ================================================================== stock rules (DB constraint chk_stock_quantity)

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
            stubUploads();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "UNLIMITED,0"}, nullValues = "NULL")
        @DisplayName("400 on create – combinations the database would reject must never reach it")
        void invalidCombinationOnCreate(StockType type, Integer quantity) {
            List<MultipartFile> files = List.of(file("a"));

            assertBadRequest(() -> service.createProduct(request(categoryId, "Mug", type, quantity), files));

            assertNothingSavedOrUploaded();
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "UNLIMITED,0"}, nullValues = "NULL")
        @DisplayName("400 on update – same rule, and the stored product is left untouched")
        void invalidCombinationOnUpdate(StockType type, Integer quantity) {
            List<MultipartFile> files = List.of(file("a"));

            assertBadRequest(() -> service.updateProduct(productId, request(categoryId, "New", type, quantity), files));

            assertNothingSavedOrUploaded();
            assertEquals("Old name", existing.getName());
            assertEquals(StockType.AVAILABLE, existing.getStockType());
            assertEquals(3, existing.getStockQuantity());
        }

        @ParameterizedTest(name = "{0} with quantity {1}")
        @CsvSource(value = {"AVAILABLE,0", "AVAILABLE,10", "UNLIMITED,NULL", "MADE_TO_ORDER,NULL"}, nullValues = "NULL")
        @DisplayName("valid combinations are saved as sent")
        void validCombinations(StockType type, Integer quantity) {
            service.createProduct(request(categoryId, "Mug", type, quantity), null);

            Product saved = savedProduct();
            assertEquals(type, saved.getStockType());
            assertEquals(quantity, saved.getStockQuantity());
        }

        // OPEN DECISION: V3 forces stock_quantity IS NULL for MADE_TO_ORDER, but the DTO/entity Javadoc say
        // the quantity is "meaningful" for MADE_TO_ORDER. This test follows the DB. If you decide that
        // MADE_TO_ORDER tracks stock, change the CHECK in V3 and flip this test.
        @Test
        @DisplayName("400 – MADE_TO_ORDER with a quantity (the DB requires NULL for it)")
        void madeToOrderWithQuantityIsRejected() {
            assertBadRequest(() -> service.createProduct(request(categoryId, "Mug", StockType.MADE_TO_ORDER, 5), null));

            assertNothingSavedOrUploaded();
        }
    }

    // ================================================================== updateProduct

    @Nested
    @DisplayName("updateProduct(productId, request, images)")
    class UpdateProduct {

        private final UUID productId = UUID.randomUUID();
        private final UUID categoryId = UUID.randomUUID();
        private Product existing;

        @BeforeEach
        void setUpExisting() {
            existing = product("Old name", "old-name", true);
            existing.getImages().add(image(existing, publicId("old-1"), true, 0));
            existing.getImages().add(image(existing, publicId("old-2"), false, 1));
            lenient().when(productRepository.findById(productId)).thenReturn(Optional.of(existing));
        }

        @Test
        @DisplayName("404 – unknown product: ProductNotFoundException carrying the id, nothing saved or uploaded")
        void productNotFound() {
            UUID unknown = UUID.randomUUID();
            when(productRepository.findById(unknown)).thenReturn(Optional.empty());
            stubCategory(categoryId);

            ProductNotFoundException exception = assertThrows(ProductNotFoundException.class,
                    () -> service.updateProduct(unknown, request(categoryId, "New", null), List.of(file("a"))));

            assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
            assertEquals(unknown, exception.getProductId());
            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("404 – unknown category: CategoryNotFoundException, product untouched, nothing saved or uploaded")
        void categoryNotFound() {
            List<MultipartFile> files = List.of(file("new"));

            CategoryNotFoundException exception = assertThrows(CategoryNotFoundException.class,
                    () -> service.updateProduct(productId, request(categoryId, "New name", null), files));

            assertEquals(categoryId, exception.getCategoryId());
            assertEquals("Old name", existing.getName());
            assertEquals("old-name", existing.getSlug());
            assertEquals(2, existing.getImages().size());
            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("overwrites every field, regenerates the slug and keeps the images when no files are sent")
        void updatesFieldsAndKeepsImages() {
            Category newCategory = stubCategory(categoryId);
            ProductResponse expected = stubSaveAndMap();
            List<ProductImage> imagesBefore = List.copyOf(existing.getImages());

            ProductResponse result = service.updateProduct(productId,
                    new ProductRequest(categoryId, "New Name", "New desc", "New story",
                            new BigDecimal("75.50"), StockType.UNLIMITED, null, true, false, null),
                    null);

            assertSame(expected, result);
            assertEquals("New Name", existing.getName());
            assertEquals("new-name", existing.getSlug());
            assertEquals("New desc", existing.getDescription());
            assertEquals("New story", existing.getStory());
            assertEquals(new BigDecimal("75.50"), existing.getPrice());
            assertEquals(StockType.UNLIMITED, existing.getStockType());
            assertNull(existing.getStockQuantity());
            assertTrue(existing.getIsCustomOrder());
            assertFalse(existing.getIsActive());
            assertSame(newCategory, existing.getCategory());
            assertIterableEquals(imagesBefore, existing.getImages());
            verify(productRepository).save(existing);
            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("optional description and story sent as null overwrite the stored values")
        void optionalFieldsOverwrittenWithNull() {
            stubCategory(categoryId);
            stubSaveAndMap();

            service.updateProduct(productId,
                    new ProductRequest(categoryId, "Mug", null, null, new BigDecimal("1.00"),
                            StockType.UNLIMITED, null, false, true, null),
                    null);

            assertNull(existing.getDescription());
            assertNull(existing.getStory());
        }

        @ParameterizedTest(name = "files = {0}")
        @NullAndEmptySource
        @DisplayName("without files the current images are kept and nothing is touched in Cloudinary")
        void withoutFilesKeepsImages(List<MultipartFile> files) {
            stubCategory(categoryId);
            stubSaveAndMap();

            service.updateProduct(productId, request(categoryId, "Mug", List.of(meta(true, 9))), files);

            assertEquals(2, existing.getImages().size());
            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("updating with the SAME name keeps the slug (a product does not collide with itself)")
        void sameNameKeepsSlug() {
            stubCategory(categoryId);
            stubSaveAndMap();
            lenient().when(productRepository.existsBySlug("old-name")).thenReturn(true);

            service.updateProduct(productId, request(categoryId, "Old name", null), null);

            assertEquals("old-name", existing.getSlug());
        }

        @Test
        @DisplayName("a different spelling that yields the same slug keeps the slug")
        void differentSpellingSameSlug() {
            stubCategory(categoryId);
            stubSaveAndMap();
            lenient().when(productRepository.existsBySlug("old-name")).thenReturn(true);

            service.updateProduct(productId, request(categoryId, "OLD NAME!!", null), null);

            assertEquals("old-name", existing.getSlug());
        }

        @Test
        @DisplayName("renaming to a name whose slug belongs to ANOTHER product appends a suffix")
        void renameCollidesWithAnotherProduct() {
            stubCategory(categoryId);
            stubSaveAndMap();
            lenient().when(productRepository.existsBySlug("taken")).thenReturn(true);

            service.updateProduct(productId, request(categoryId, "Taken", null), null);

            assertEquals("taken-1", existing.getSlug());
        }

        @Test
        @DisplayName("400 – a name without sluggable characters is rejected and the product stays untouched")
        void unsluggableName() {
            stubCategory(categoryId);
            stubSaveAndMap();

            assertBadRequest(() -> service.updateProduct(productId, request(categoryId, "!!!", null), null));

            assertEquals("Old name", existing.getName());
            assertEquals("old-name", existing.getSlug());
            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("sending files replaces the images; the old assets are deleted from Cloudinary AFTER saving")
        void replacesImagesAndDeletesOldAssets() {
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.updateProduct(productId, request(categoryId, "Old name", List.of(meta(true, 2))),
                    List.of(file("new")));

            assertEquals(1, existing.getImages().size());
            ProductImage image = existing.getImages().get(0);
            assertEquals(publicId("new"), image.getCloudinaryId());
            assertTrue(image.getIsPrimary());
            assertEquals(2, image.getSortOrder());
            assertSame(existing, image.getProduct());

            InOrder order = inOrder(productRepository, cloudinaryService);
            order.verify(productRepository).save(existing);
            order.verify(cloudinaryService, times(2)).delete(anyString(), eq(IMAGE));
            verify(cloudinaryService).delete(publicId("old-1"), IMAGE);
            verify(cloudinaryService).delete(publicId("old-2"), IMAGE);
            verify(cloudinaryService, never()).delete(eq(publicId("new")), anyString());
        }

        @Test
        @DisplayName("replacing images without metadata: first new image is primary, sortOrder is the index")
        void replacesImagesWithDefaults() {
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();

            service.updateProduct(productId, request(categoryId, "Mug", null), List.of(file("a"), file("b")));

            assertEquals(List.of(true, false), primaries(existing));
            assertEquals(List.of(0, 1), sortOrders(existing));
        }

        @Test
        @DisplayName("more than one primary in the new images: 400, old images and old assets untouched")
        void multiplePrimariesAreRejected() {
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            List<MultipartFile> files = List.of(file("a"), file("b"));

            assertBadRequest(() -> service.updateProduct(productId,
                    request(categoryId, "Mug", List.of(meta(true, 0), meta(true, 1))), files));

            assertNothingSavedOrUploaded();
            assertEquals(2, existing.getImages().size());
        }

        @ParameterizedTest(name = "invalid file #{index}")
        @MethodSource(SOURCE + "invalidImages")
        @DisplayName("an invalid new image: 400, nothing uploaded, old assets NOT deleted")
        void invalidImageIsRejected(MultipartFile invalid) {
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            List<MultipartFile> files = List.of(file("good"), invalid);

            assertBadRequest(() -> service.updateProduct(productId, request(categoryId, "Mug", null), files));

            assertNothingSavedOrUploaded();
        }

        @Test
        @DisplayName("Cloudinary fails midway while replacing: error propagated, partial uploads cleaned, old assets kept, nothing saved")
        void cloudinaryFailsWhileReplacing() {
            stubCategory(categoryId);
            stubSaveAndMap();
            stubUploads();
            MultipartFile a = file("a");
            MultipartFile b = file("b");
            stubUploadFailure(b);

            assertThrows(CloudinaryUploadException.class,
                    () -> service.updateProduct(productId, request(categoryId, "Mug", null), List.of(a, b)));

            verify(cloudinaryService).delete(publicId("a"), IMAGE);
            verify(cloudinaryService, never()).delete(eq(publicId("old-1")), anyString());
            verify(cloudinaryService, never()).delete(eq(publicId("old-2")), anyString());
            verify(productRepository, never()).save(any(Product.class));
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("saving fails after uploading new images: new assets are deleted, old assets are kept")
        void saveFailureKeepsOldAssets() {
            stubCategory(categoryId);
            stubUploads();
            lenient().when(productRepository.save(existing)).thenThrow(new OptimisticLockingFailureException("stale"));

            assertThrows(OptimisticLockingFailureException.class,
                    () -> service.updateProduct(productId, request(categoryId, "Mug", null), List.of(file("new"))));

            verify(cloudinaryService).delete(publicId("new"), IMAGE);
            verify(cloudinaryService, never()).delete(eq(publicId("old-1")), anyString());
            verify(cloudinaryService, never()).delete(eq(publicId("old-2")), anyString());
            verifyNoInteractions(productMapper);
        }

        @Test
        @DisplayName("a failure while saving (no new images) is propagated and the mapper is never called")
        void saveFailureWithoutImages() {
            stubCategory(categoryId);
            lenient().when(productRepository.save(existing)).thenThrow(new OptimisticLockingFailureException("stale"));

            assertThrows(OptimisticLockingFailureException.class,
                    () -> service.updateProduct(productId, request(categoryId, "Mug", null), null));

            verifyNoInteractions(productMapper, cloudinaryService);
        }
    }

    // ================================================================== deleteProduct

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
        @DisplayName("images stay in Cloudinary: a soft-deleted product must be recoverable")
        void keepsCloudinaryAssets() {
            Product mug = product("Mug", "mug", true);
            mug.getImages().add(image(mug, publicId("mug"), true, 0));
            UUID productId = UUID.randomUUID();
            when(productRepository.findById(productId)).thenReturn(Optional.of(mug));

            service.deleteProduct(productId);

            verifyNoInteractions(cloudinaryService);
            assertEquals(1, mug.getImages().size());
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

    // ================================================================== toggleActive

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