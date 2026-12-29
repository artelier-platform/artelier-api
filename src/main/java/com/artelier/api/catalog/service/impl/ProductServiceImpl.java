package com.artelier.api.catalog.service.impl;

import java.util.regex.Pattern;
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
import com.artelier.api.catalog.service.ProductImageService;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.util.Arguments;
import com.artelier.api.shared.web.PageUtils;
import lombok.AllArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.artelier.api.shared.web.PageUtils.sanitize;
import static com.artelier.api.shared.util.SlugUtils.baseSlug;

/**
 * Default {@link ProductService} implementation.
 *
 * <p>Owns the catalog domain rules: slug generation, soft deletion, stock rules,
 * image validation, Cloudinary upload/cleanup and cache invalidation.</p>
 *
 * <p>Reads are cached under the {@code products} cache. Every write evicts the
 * entire cache.</p>
 */
@AllArgsConstructor
@Service
@Transactional
public class ProductServiceImpl implements ProductService {

    private static final PageUtils.PagePolicy PAGE_POLICY = new PageUtils.PagePolicy(
            Set.of("name", "price", "createdAt"),
            Sort.by(Sort.Direction.DESC, "createdAt"),
            100
    );
    private final ProductImageService productImageService;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductMapper productMapper;

    /**
     * Sanitizes pagination/sorting against {@link #PAGE_POLICY}, queries active
     * products (optionally filtered by {@code categoryId}), and caches the
     * resulting page under {@code products}.
     *
     * @param categoryId optional category identifier to filter active products
     * @param pageable   requested pagination and sorting parameters
     * @return page of active products mapped to {@link ProductResponse}
     */
    @Cacheable(
            value = "products",
            key = "(#categoryId != null ? #categoryId : 'all')"
                    + " + '-' + #pageable.pageNumber"
                    + " + '-' + #pageable.pageSize"
                    + " + '-' + #pageable.sort"
    )
    @Transactional(readOnly = true)
    @Override
    public Page<ProductResponse> getAllProducts(UUID categoryId, Pageable pageable) {
        Pageable safe = sanitize(pageable, PAGE_POLICY);

        Page<Product> page = categoryId != null
                ? productRepository.findByCategoryIdAndIsActiveTrue(categoryId, safe)
                : productRepository.findByIsActiveTrue(safe);

        return page.map(productMapper::toResponse);
    }

    /**
     * Retrieves a single active product by identifier.
     *
     * @param id product identifier; must not be {@code null}
     * @return matching active product mapped to {@link ProductResponse}
     * @throws ProductNotFoundException if no active product exists with {@code id}
     */
    @Transactional(readOnly = true)
    @Override
    public ProductResponse getById(UUID id) {
        Arguments.requireNonNull(id, "product id");

        Product product = productRepository.findById(id)
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .orElseThrow(() -> ProductNotFoundException.byId(id));

        return productMapper.toResponse(product);
    }

    /**
     * Validates stock rules, resolves the target category, attaches uploaded
     * images, persists the product, and evicts the {@code products} cache.
     *
     * <p>If persisting fails after images are attached, attempts best-effort
     * cleanup of the uploaded Cloudinary assets before rethrowing.</p>
     *
     * @param request product payload and optional per-image metadata
     * @param images  uploaded image files coordinated by index with metadata
     * @return created product mapped to {@link ProductResponse}
     * @throws ArtelierException       if stock type and quantity are inconsistent
     * @throws CategoryNotFoundException if the referenced category does not exist
     */
    @CacheEvict(value = "products", allEntries = true)
    @Override
    public ProductResponse createProduct(ProductRequest request, List<MultipartFile> images) {
        validateStock(request.stockType(), request.stockQuantity());

        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> CategoryNotFoundException.byId(request.categoryId()));

        String slug = uniqueSlug(baseSlug(request.name()), null);
        Product product = productMapper.toEntity(request, category, slug);

        productImageService.attachImages(product, images, request.images());

        try {
            return productMapper.toResponse(productRepository.save(product));
        } catch (RuntimeException e) {
            productImageService.deleteAssets(product.getImages());
            throw e;
        }
    }

    /**
     * Updates an existing product, optionally replacing its images when
     * {@code images} is non-empty, and evicts the {@code products} cache.
     *
     * <p>If saving fails after image replacement, attempts best-effort
     * deletion of the assets currently attached to {@code product}.</p>
     *
     * @param productId identifier of the product to update
     * @param request   updated product fields and optional image metadata
     * @param images    replacement image files; {@code null} or empty leaves images intact
     * @return updated product mapped to {@link ProductResponse}
     * @throws ProductNotFoundException  if no product exists with {@code productId}
     * @throws CategoryNotFoundException if the referenced category does not exist
     * @throws ArtelierException         if stock type and quantity are inconsistent
     */
    @CacheEvict(value = "products", allEntries = true)
    @Override
    public ProductResponse updateProduct(UUID productId, ProductRequest request, List<MultipartFile> images) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> CategoryNotFoundException.byId(request.categoryId()));

        validateStock(request.stockType(), request.stockQuantity());

        String slug = slugForUpdate(product, baseSlug(request.name()));

        if (images != null && !images.isEmpty()) {
            productImageService.replaceImages(product, images, request.images());
        }

        productMapper.updateEntity(request, category, slug, product);

        try {
            return productMapper.toResponse(productRepository.save(product));
        } catch (RuntimeException e) {
            productImageService.deleteAssets(product.getImages());
            throw e;
        }
    }

    /**
     * Soft-deletes a product by setting {@code deletedAt}, triggers best-effort
     * deletion of its Cloudinary assets, and evicts the {@code products} cache.
     *
     * @param productId identifier of the product to soft-delete
     * @throws ProductNotFoundException if no product exists with {@code productId}
     */
    @CacheEvict(value = "products", allEntries = true)
    @Override
    public void deleteProduct(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        product.setDeletedAt(Instant.now());
        productImageService.deleteAssets(product.getImages());
        productRepository.save(product);
    }

    /**
     * Flips the {@code isActive} flag of a product, persists the change, and
     * evicts the {@code products} cache.
     *
     * @param productId identifier of the product to toggle
     * @return updated product mapped to {@link ProductResponse}
     * @throws ProductNotFoundException if no product exists with {@code productId}
     */
    @CacheEvict(value = "products", allEntries = true)
    @Override
    public ProductResponse toggleActive(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        product.setIsActive(!product.getIsActive());

        return productMapper.toResponse(productRepository.save(product));
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private String slugForUpdate(Product product, String base) {
        String current = product.getSlug();
        if (current != null && current.matches(Pattern.quote(base) + "(-\\d+)?")) {
            return current;
        }
        return uniqueSlug(base, product.getId());
    }

    private String uniqueSlug(String base, UUID ownId) {
        String candidate = base;
        for (int suffix = 2; isSlugTaken(candidate, ownId); suffix++) {
            candidate = base + "-" + suffix;
        }
        return candidate;
    }

    private boolean isSlugTaken(String slug, UUID ownId) {
        return ownId == null
                ? productRepository.existsBySlug(slug)
                : productRepository.existsBySlugAndIdNot(slug, ownId);
    }

    /** Mirror of the DB constraint chk_stock_quantity. */
    private static void validateStock(StockType type, Integer quantity) {
        boolean valid = type == StockType.AVAILABLE
                ? quantity != null && quantity >= 0
                : quantity == null;
        if (!valid) {
            throw ArtelierException.badRequest(
                    "Invalid stock: " + type + " with quantity " + quantity);
        }
    }

}