package com.artelier.api.catalog.service.impl;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.entity.ProductImage;
import com.artelier.api.catalog.exception.CategoryNotFoundException;
import com.artelier.api.catalog.exception.DuplicateSlugException;
import com.artelier.api.catalog.exception.ProductNotFoundException;
import com.artelier.api.catalog.mapper.ProductMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.catalog.util.ImageValidator;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import lombok.AllArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Default {@link ProductService} implementation.
 *
 * <p>Owns the catalog domain rules: slug generation, soft deletion, image
 * validation, Cloudinary upload and cache invalidation.</p>
 *
 * <p>Reads are cached under the {@code products} cache. Every write operation
 * evicts the entire cache, which is acceptable because mutations are rare
 * compared to reads; if write throughput becomes an issue, the eviction can be
 * narrowed down to the affected page keys.</p>
 *
 * <p>Lookup failures are reported through the catalog-specific exceptions
 * {@link ProductNotFoundException} and {@link CategoryNotFoundException}, and
 * uniqueness violations through {@link DuplicateSlugException}, so callers and
 * the global exception handler can distinguish them without parsing messages.</p>
 *
 * @see ProductService
 */
@AllArgsConstructor
@Service
public class ProductServiceImpl implements ProductService {

    private static final String SLUG_SEPARATOR = "-";

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final CloudinaryService cloudinaryService;

    // ─── Reads ────────────────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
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
        Page<Product> page = categoryId != null
                ? productRepository.findByCategoryId(categoryId, pageable)
                : productRepository.findAll(pageable);

        return page.map(productMapper::toResponse);
    }

    /**
     * {@inheritDoc}
     */
    @Transactional(readOnly = true)
    @Override
    public ProductResponse getBySlug(String slug) {
        return productMapper.toResponse(
                productRepository.findBySlug(slug)
                        .orElseThrow(() -> ProductNotFoundException.bySlug(slug))
        );
    }

    // ─── Writes ───────────────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
     */
    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public ProductResponse createProduct(ProductRequest request, List<MultipartFile> images) {
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new CategoryNotFoundException(request.categoryId()));

        Product product = Product.create(request, category, generateSlug(request.name()));

        attachImages(product, images, request.images());

        return productMapper.toResponse(productRepository.save(product));
    }

    /**
     * {@inheritDoc}
     */
    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public ProductResponse updateProduct(UUID productId, ProductRequest request, List<MultipartFile> images) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new CategoryNotFoundException(request.categoryId()));

        product.setName(request.name());
        product.setSlug(generateSlug(request.name()));
        product.setDescription(request.description());
        product.setStory(request.story());
        product.setPrice(request.price());
        product.setStockType(request.stockType());
        product.setStockQuantity(request.stockQuantity());
        product.setIsCustomOrder(request.isCustomOrder());
        product.setIsActive(request.isActive());
        product.setCategory(category);

        if (images != null && !images.isEmpty()) {
            product.getImages().clear();
            attachImages(product, images, request.images());
        }

        return productMapper.toResponse(productRepository.save(product));
    }

    /**
     * {@inheritDoc}
     */
    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public void deleteProduct(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        product.setDeletedAt(Instant.now());
        productRepository.save(product);
    }

    /**
     * {@inheritDoc}
     */
    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public ProductResponse toggleActive(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        product.setIsActive(!product.getIsActive());

        return productMapper.toResponse(productRepository.save(product));
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /**
     * Validates, uploads and attaches the given files to the product.
     *
     * <p>Files and metadata are coordinated by index: {@code files.get(i)}
     * corresponds to {@code metadata.get(i)}. If {@code metadata} is {@code null},
     * shorter than {@code files}, or missing at a given index, safe defaults are
     * applied:</p>
     * <ul>
     *   <li>The first image defaults to {@code isPrimary = true}.</li>
     *   <li>{@code sortOrder} defaults to the file's index position.</li>
     * </ul>
     *
     * <p>Each file is validated with {@link ImageValidator} before being
     * uploaded, so invalid payloads fail fast without consuming Cloudinary
     * quota or leaving orphaned assets.</p>
     *
     * @param product  the product to attach images to
     * @param files    multipart files uploaded by the client
     * @param metadata display metadata (isPrimary, sortOrder) sent alongside the files
     */
    private void attachImages(Product product, List<MultipartFile> files, List<ProductImageRequest> metadata) {
        if (files == null || files.isEmpty()) {
            return;
        }

        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);
            ImageValidator.validate(file);

            CloudinaryUploadResponse uploaded = cloudinaryService.upload(file);

            ProductImageRequest meta = (metadata != null && i < metadata.size())
                    ? metadata.get(i)
                    : null;

            boolean isPrimary = meta != null
                    ? Boolean.TRUE.equals(meta.isPrimary())
                    : i == 0;
            int sortOrder = (meta != null && meta.sortOrder() != null)
                    ? meta.sortOrder()
                    : i;

            ProductImage image = new ProductImage();
            image.setUrl(uploaded.getSecureUrl());
            image.setCloudinaryId(uploaded.getPublicId());
            image.setIsPrimary(isPrimary);
            image.setSortOrder(sortOrder);
            image.setProduct(product);
            product.getImages().add(image);
        }
    }

    /**
     * Generates a unique slug from the given name, suffixing with a counter
     * when a collision is detected.
     *
     * @param name the product name
     * @return a slug unique across all products
     * @throws DuplicateSlugException never thrown from here, kept for
     *         documentation symmetry: slug collisions are resolved silently
     *         by the incremental counter
     */
    private String generateSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s-]", "")
                .replaceAll("\\s+", SLUG_SEPARATOR);

        if (!productRepository.existsBySlug(base)) {
            return base;
        }

        int suffix = 1;
        String candidate;
        do {
            candidate = base + SLUG_SEPARATOR + suffix++;
        } while (productRepository.existsBySlug(candidate));

        return candidate;
    }
}