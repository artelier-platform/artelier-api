package com.artelier.api.catalog.service.impl;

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
import com.artelier.api.catalog.repository.ProductSpecs;
import com.artelier.api.catalog.service.ProductImageService;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.util.Arguments;
import com.artelier.api.shared.web.PageUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.artelier.api.shared.util.SlugUtils.baseSlug;
import static com.artelier.api.shared.web.PageUtils.sanitize;

/**
 * Default {@link ProductService} implementation.
 *
 * <p>Owns the catalog domain rules: slug generation, soft deletion, stock rules,
 * image validation, Cloudinary upload/cleanup and cache invalidation.</p>
 *
 * <p>Reads are cached under the {@code products} cache. Every write evicts the
 * entire cache.</p>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ProductServiceImpl implements ProductService {

    /**
     * Pagination and sorting policy for product queries, allowing sorting by
     * {@code name}, {@code price}, or {@code createdAt} (defaulting to the newest
     * first) up to 100 items per page.
     */
    private static final PageUtils.PagePolicy PAGE_POLICY = new PageUtils.PagePolicy(
            Set.of("name", "price", "createdAt"),
            Sort.by(Sort.Direction.DESC, "createdAt"),
            100
    );

    /** Service managing product image uploads, replacements, and asset cleanup. */
    private final ProductImageService productImageService;

    /** Repository used to resolve and validate product categories. */
    private final CategoryRepository categoryRepository;

    /** Repository for persisting and querying product entities. */
    private final ProductRepository productRepository;

    /** Mapper converting between product entities, request DTOs, and response DTOs. */
    private final ProductMapper productMapper;

    /** Service used to retrieve product reviews and aggregated review summaries. */
    private final ReviewService reviewService;

    // -------------------------------------------------------------------------
    // Queries
    // -------------------------------------------------------------------------

    /**
     * Sanitizes pagination/sorting against {@link #PAGE_POLICY}, queries active
     * products (optionally filtered by {@code categoryId}), and caches the
     * resulting page under {@code products}.
     *
     * @param categoryId optional category identifier to filter active products
     * @param pageable   requested pagination and sorting parameters
     * @return page of active products mapped to {@link ProductResponse}
     */
    @Override
    @Transactional(readOnly = true)
    @Cacheable(
            value = "products",
            key = "(#categoryId != null ? #categoryId : 'all')"
                    + " + '-' + #pageable.pageNumber"
                    + " + '-' + #pageable.pageSize"
                    + " + '-' + #pageable.sort"
    )
    public Page<ProductResponse> getAllProducts(UUID categoryId, Pageable pageable) {
        Pageable safe = sanitize(pageable, PAGE_POLICY);

        Page<Product> page = categoryId != null
                ? productRepository.findByCategoryIdAndIsActiveTrue(categoryId, safe)
                : productRepository.findByIsActiveTrue(safe);

        return page.map(productMapper::toResponse);
    }

    /**
     * Lists active and inactive products for administration. Pagination and
     * sorting follow {@link #PAGE_POLICY}; results are not cached so the panel
     * always reflects the current state.
     *
     * @param search     optional text matched against name or slug
     * @param categoryId optional category identifier
     * @param active     optional visibility filter
     * @param pageable   requested pagination and sorting; must not be {@code null}
     * @return page of matching products mapped to {@link ProductResponse}
     */
    @Override
    @Transactional(readOnly = true)
    public Page<ProductResponse> listForAdmin(String search, UUID categoryId, Boolean active, Pageable pageable) {
        Arguments.requireNonNull(pageable, "pageable");

        Specification<Product> spec = Specification
                .where(ProductSpecs.nameContains(search))
                .and(ProductSpecs.hasCategory(categoryId))
                .and(ProductSpecs.hasActive(active));

        return productRepository.findAll(spec, sanitize(pageable, PAGE_POLICY))
                .map(productMapper::toResponse);
    }

    /**
     * Retrieves a single active product by identifier.
     *
     * @param id product identifier; must not be {@code null}
     * @return matching active product mapped to {@link ProductResponse}
     * @throws ProductNotFoundException if no active product exists with {@code id}
     */
    @Override
    @Transactional(readOnly = true)
    public ProductResponse getById(UUID id) {
        Arguments.requireNonNull(id, "product id");

        Product product = productRepository.findById(id)
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .orElseThrow(() -> ProductNotFoundException.byId(id));

        return productMapper.toResponse(product);
    }

    /**
     * Searches active products by name using case- and accent-insensitive matching,
     * optionally filtered by category.
     *
     * <p>When {@code pageable} does not request a supported sort property from
     * {@link #PAGE_POLICY}, applies relevance ordering from
     * {@link ProductSpecs#orderByRelevance(String)} and strips sort metadata from
     * the page request so JPA does not conflict with the specification ordering.</p>
     *
     * @param term       non-null, non-blank search term
     * @param categoryId optional category identifier to filter results
     * @param pageable   requested pagination and sorting parameters; must not be {@code null}
     * @return page of matching active products mapped to {@link ProductResponse}
     */
    @Override
    @Transactional(readOnly = true)
    public Page<ProductResponse> searchProducts(String term, UUID categoryId, Pageable pageable) {
        Arguments.requireNonNull(term, "search term");
        Arguments.requireNonBlank(term, "search term");
        Arguments.requireNonNull(pageable, "pageable");

        Pageable safe = sanitize(pageable, PAGE_POLICY);

        boolean clientSorted = pageable.getSort().stream()
                .anyMatch(order -> PAGE_POLICY.sortable().contains(order.getProperty()));

        Specification<Product> spec = Specification
                .where(ProductSpecs.isActive())
                .and(ProductSpecs.hasCategory(categoryId))
                .and(ProductSpecs.nameContains(term));

        if (!clientSorted) {
            spec = spec.and(ProductSpecs.orderByRelevance(term));
            safe = PageRequest.of(safe.getPageNumber(), safe.getPageSize());
        }

        return productRepository.findAll(spec, safe)
                .map(productMapper::toResponse);
    }

    /**
     * Delegates retrieval of paginated reviews for a product to {@link ReviewService}.
     *
     * @param productId identifier of the product whose reviews are requested
     * @param pageable  pagination and sorting parameters
     * @return page of {@link ReviewResponse} entries for the product
     */
    @Override
    @Transactional(readOnly = true)
    public Page<ReviewResponse> getProductReviews(UUID productId, Pageable pageable) {
        return reviewService.getProductReviews(productId, pageable);
    }

    /**
     * Delegates retrieval of aggregated review metrics for a product to {@link ReviewService}.
     *
     * @param productId identifier of the product to summarize
     * @return {@link ReviewSummaryResponse} containing the product's review summary
     */
    @Override
    @Transactional(readOnly = true)
    public ReviewSummaryResponse getProductReviewSummary(UUID productId) {
        return reviewService.getProductSummary(productId);
    }

    // -------------------------------------------------------------------------
    // Commands
    // -------------------------------------------------------------------------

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
     * @throws ArtelierException           if stock type and quantity are inconsistent
     * @throws CategoryNotFoundException if the referenced category does not exist
     */
    @Override
    @CacheEvict(value = "products", allEntries = true)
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
    @Override
    @CacheEvict(value = "products", allEntries = true)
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
     * Deletes a single image from a product and persists the updated entity.
     *
     * @param productId identifier of the product owning the image
     * @param imageId   identifier of the image to remove
     * @return updated product mapped to {@link ProductResponse}
     * @throws ProductNotFoundException if no product exists with {@code productId}
     */
    @Override
    public ProductResponse deleteProductImage(UUID productId, UUID imageId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        productImageService.deleteImage(product, imageId);

        Product saved = productRepository.save(product);

        return productMapper.toResponse(saved);
    }

    /**
     * Soft-deletes a product by setting {@code deletedAt}, triggers best-effort
     * deletion of its Cloudinary assets, and evicts the {@code products} cache.
     *
     * @param productId identifier of the product to soft-delete
     * @throws ProductNotFoundException if no product exists with {@code productId}
     */
    @Override
    @CacheEvict(value = "products", allEntries = true)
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
    @Override
    @CacheEvict(value = "products", allEntries = true)
    public ProductResponse toggleActive(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        product.setIsActive(!product.getIsActive());

        return productMapper.toResponse(productRepository.save(product));
    }

    // -------------------------------------------------------------------------
    // Slug & stock helpers
    // -------------------------------------------------------------------------

    /**
     * Reuses the current slug when the product name still matches it (with or
     * without a numeric suffix); otherwise generates a new unique slug.
     */
    private String slugForUpdate(Product product, String base) {
        String current = product.getSlug();
        if (current != null && current.matches(Pattern.quote(base) + "(-\\d+)?")) {
            return current;
        }
        return uniqueSlug(base, product.getId());
    }

    /**
     * Generates a unique slug by appending an incrementing numeric suffix when
     * {@code base} is already taken.
     */
    private String uniqueSlug(String base, UUID ownId) {
        String candidate = base;
        for (int suffix = 2; isSlugTaken(candidate, ownId); suffix++) {
            candidate = base + "-" + suffix;
        }
        return candidate;
    }

    /**
     * Checks whether a slug is already in use, optionally excluding {@code ownId}.
     */
    private boolean isSlugTaken(String slug, UUID ownId) {
        return ownId == null
                ? productRepository.existsBySlug(slug)
                : productRepository.existsBySlugAndIdNot(slug, ownId);
    }

    /**
     * Validates consistency between stock tracking mode and quantity.
     * Mirrors the DB constraint {@code chk_stock_quantity}.
     */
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