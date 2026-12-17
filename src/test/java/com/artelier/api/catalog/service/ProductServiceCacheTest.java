package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.mapper.ProductMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.ProductServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(ProductServiceCacheTest.CacheTestConfig.class)
@DisplayName("ProductService – caching")
class ProductServiceCacheTest {

    private static final Pageable PAGE = PageRequest.of(0, 20);
    private static final UUID CATEGORY_A = UUID.randomUUID();
    private static final UUID CATEGORY_B = UUID.randomUUID();
    private static final String SOURCE = "com.artelier.api.catalog.service.ProductServiceCacheTest#";

    @Configuration
    @EnableCaching
    static class CacheTestConfig {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager("products");
        }

        @Bean
        CategoryRepository categoryRepository() {
            return mock(CategoryRepository.class);
        }

        @Bean
        ProductRepository productRepository() {
            return mock(ProductRepository.class);
        }

        @Bean
        ProductMapper productMapper() {
            return mock(ProductMapper.class);
        }

        @Bean
        ProductImageService productImageService() {
            return mock(ProductImageService.class);
        }

        @Bean
        ProductService productService(ProductImageService productImageService,
                                      CategoryRepository categoryRepository,
                                      ProductRepository productRepository,
                                      ProductMapper productMapper) {
            return new ProductServiceImpl(productImageService, categoryRepository, productRepository, productMapper);
        }
    }

    @Autowired
    private ProductService service;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductMapper productMapper;
    @Autowired
    private ProductImageService productImageService;
    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void resetState() {
        reset(productRepository, categoryRepository, productMapper, productImageService);
        Cache cache = cacheManager.getCache("products");
        if (cache != null) {
            cache.clear();
        }
        when(productRepository.findByIsActiveTrue(any(Pageable.class)))
                .thenAnswer(inv -> Page.empty(inv.getArgument(0)));
        when(productRepository.findByCategoryIdAndIsActiveTrue(any(), any(Pageable.class)))
                .thenAnswer(inv -> Page.empty(inv.getArgument(1)));
    }

    private int listingReads() {
        return (int) mockingDetails(productRepository).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("findByIsActiveTrue")
                        || i.getMethod().getName().equals("findByCategoryIdAndIsActiveTrue"))
                .count();
    }

    private static Product product() {
        return Product.builder()
                .id(UUID.randomUUID())
                .name("Mug")
                .slug("mug")
                .price(new BigDecimal("10.00"))
                .stockType(StockType.UNLIMITED)
                .isActive(true)
                .isCustomOrder(false)
                .build();
    }

    private static ProductRequest request() {
        return new ProductRequest(CATEGORY_A, "Mug", "d", "s", new BigDecimal("10.00"),
                StockType.UNLIMITED, null, false, true, null);
    }

    private void stubExistingProductAndCategory(UUID productId) {
        Category category = new Category();
        category.setId(CATEGORY_A);
        when(categoryRepository.findById(CATEGORY_A)).thenReturn(Optional.of(category));
        when(productRepository.findById(productId)).thenReturn(Optional.of(product()));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void assertListingIsEvictedBy(Runnable write) {
        service.getAllProducts(null, PAGE);
        service.getAllProducts(null, PAGE);
        assertEquals(1, listingReads(), "precondition: the second identical read must be served from cache");

        write.run();

        service.getAllProducts(null, PAGE);
        assertEquals(2, listingReads(), "the write must have invalidated the cached listing");
    }

    static Stream<Arguments> differentKeys() {
        return Stream.of(
                arguments("another page", null, PageRequest.of(1, 20)),
                arguments("another size", null, PageRequest.of(0, 10)),
                arguments("another sort", null, PageRequest.of(0, 20, Sort.by("price"))),
                arguments("a category filter", CATEGORY_A, PageRequest.of(0, 20)),
                arguments("another sort direction", null, PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "name")))
        );
    }

    @Test
    @DisplayName("the same listing requested twice hits the database once")
    void sameListingIsCached() {
        service.getAllProducts(null, PAGE);
        service.getAllProducts(null, PAGE);

        assertEquals(1, listingReads());
    }

    @Test
    @DisplayName("the same category listing requested twice hits the database once")
    void sameCategoryListingIsCached() {
        service.getAllProducts(CATEGORY_A, PAGE);
        service.getAllProducts(CATEGORY_A, PAGE);

        assertEquals(1, listingReads());
    }

    @ParameterizedTest(name = "{0} is cached separately")
    @MethodSource(SOURCE + "differentKeys")
    @DisplayName("listings that differ in page, size, sort or category never share a cache entry")
    void differentKeysDoNotShareEntries(String label, UUID categoryId, Pageable pageable) {
        service.getAllProducts(null, PAGE);
        service.getAllProducts(categoryId, pageable);

        assertEquals(2, listingReads());
    }

    @Test
    @DisplayName("two different categories never share a cache entry")
    void differentCategoriesDoNotShareEntries() {
        service.getAllProducts(CATEGORY_A, PAGE);
        service.getAllProducts(CATEGORY_B, PAGE);

        assertEquals(2, listingReads());
    }

    @Test
    @DisplayName("'no category' and a real category never share a cache entry")
    void noCategoryIsNotACategory() {
        service.getAllProducts(null, PAGE);
        service.getAllProducts(CATEGORY_A, PAGE);
        service.getAllProducts(null, PAGE);
        service.getAllProducts(CATEGORY_A, PAGE);

        assertEquals(2, listingReads());
    }

    @Test
    @DisplayName("the detail by id is never cached, so a toggle or delete is visible immediately")
    void detailByIdIsNotCached() {
        UUID id = UUID.randomUUID();
        when(productRepository.findById(id)).thenReturn(Optional.of(product()));

        service.getById(id);
        service.getById(id);

        verify(productRepository, times(2)).findById(id);
    }

    @Test
    @DisplayName("createProduct invalidates the cached listing")
    void createEvicts() {
        Category category = new Category();
        category.setId(CATEGORY_A);
        when(categoryRepository.findById(CATEGORY_A)).thenReturn(Optional.of(category));
        when(productMapper.toEntity(any(ProductRequest.class), any(Category.class), anyString()))
                .thenAnswer(inv -> product());
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        assertListingIsEvictedBy(() -> service.createProduct(request(), null));
    }

    @Test
    @DisplayName("updateProduct invalidates the cached listing")
    void updateEvicts() {
        UUID productId = UUID.randomUUID();
        stubExistingProductAndCategory(productId);

        assertListingIsEvictedBy(() -> service.updateProduct(productId, request(), null));
    }

    @Test
    @DisplayName("deleteProduct invalidates the cached listing (a deleted product must disappear)")
    void deleteEvicts() {
        UUID productId = UUID.randomUUID();
        stubExistingProductAndCategory(productId);

        assertListingIsEvictedBy(() -> service.deleteProduct(productId));
    }

    @Test
    @DisplayName("toggleActive invalidates the cached listing (a deactivated product must disappear)")
    void toggleEvicts() {
        UUID productId = UUID.randomUUID();
        stubExistingProductAndCategory(productId);

        assertListingIsEvictedBy(() -> service.toggleActive(productId));
    }

    @Test
    @DisplayName("a write invalidates EVERY cached listing, not only the first page")
    void writeEvictsAllEntries() {
        UUID productId = UUID.randomUUID();
        stubExistingProductAndCategory(productId);

        service.getAllProducts(null, PAGE);
        service.getAllProducts(CATEGORY_A, PAGE);
        service.getAllProducts(null, PageRequest.of(3, 5, Sort.by("price")));
        assertEquals(3, listingReads());

        service.toggleActive(productId);

        service.getAllProducts(null, PAGE);
        service.getAllProducts(CATEGORY_A, PAGE);
        service.getAllProducts(null, PageRequest.of(3, 5, Sort.by("price")));
        assertEquals(6, listingReads());
    }
}