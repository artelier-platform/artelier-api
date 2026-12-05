package com.artelier.api.catalog.service.impl;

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
import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.catalog.util.ImageValidator;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import com.artelier.api.shared.exception.ArtelierException;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Default {@link ProductService} implementation.
 *
 * <p>Owns the catalog domain rules: slug generation, soft deletion, stock rules,
 * image validation, Cloudinary upload/cleanup and cache invalidation.</p>
 *
 * <p>Reads are cached under the {@code products} cache. Every write evicts the
 * entire cache.</p>
 */
@Slf4j
@AllArgsConstructor
@Service
public class ProductServiceImpl implements ProductService {

    private static final String SLUG_SEPARATOR = "-";
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE = Set.of("name", "price", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final CloudinaryService cloudinaryService;

    // ─── Reads ────────────────────────────────────────────────────────────────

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
        Pageable safe = sanitize(pageable);

        Page<Product> page = categoryId != null
                ? productRepository.findByCategoryIdAndIsActiveTrue(categoryId, safe)
                : productRepository.findByIsActiveTrue(safe);

        return page.map(productMapper::toResponse);
    }

    @Transactional(readOnly = true)
    @Override
    public ProductResponse getBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            throw ProductNotFoundException.bySlug(slug);
        }

        Product product = productRepository.findBySlug(slug)
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .orElseThrow(() -> ProductNotFoundException.bySlug(slug));

        return productMapper.toResponse(product);
    }

    // ─── Writes ───────────────────────────────────────────────────────────────

    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public ProductResponse createProduct(ProductRequest request, List<MultipartFile> images) {
        validateStock(request.stockType(), request.stockQuantity());
        String baseSlug = baseSlug(request.name());

        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> CategoryNotFoundException.byId(request.categoryId()));

        List<ImagePlan> plan = planImages(images, request.images());

        Product product = Product.create(request, category, uniqueSlug(baseSlug));

        List<String> uploadedIds = new ArrayList<>();
        try {
            attachImages(product, plan, uploadedIds);
            return productMapper.toResponse(productRepository.save(product));
        } catch (RuntimeException e) {
            deleteAssets(uploadedIds);
            throw e;
        }
    }

    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public ProductResponse updateProduct(UUID productId, ProductRequest request, List<MultipartFile> images) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() ->  CategoryNotFoundException.byId(request.categoryId()));

        validateStock(request.stockType(), request.stockQuantity());
        String baseSlug = baseSlug(request.name());

        boolean replaceImages = images != null && !images.isEmpty();
        List<ImagePlan> plan = replaceImages ? planImages(images, request.images()) : List.of();

        // Everything that can fail has been checked; uploads come next and are
        // the only step that can leave side effects outside the transaction.
        List<String> uploadedIds = new ArrayList<>();
        List<ProductImage> newImages = new ArrayList<>();
        if (replaceImages) {
            try {
                for (ImagePlan p : plan) {
                    newImages.add(upload(p, uploadedIds));
                }
            } catch (RuntimeException e) {
                deleteAssets(uploadedIds);
                throw e;
            }
        }

        List<String> oldIds = replaceImages
                ? product.getImages().stream().map(ProductImage::getCloudinaryId).toList()
                : List.of();

        product.setName(request.name());
        product.setSlug(keepOrGenerateSlug(product.getSlug(), baseSlug));
        product.setDescription(request.description());
        product.setStory(request.story());
        product.setPrice(request.price());
        product.setStockType(request.stockType());
        product.setStockQuantity(request.stockQuantity());
        product.setIsCustomOrder(request.isCustomOrder());
        product.setIsActive(request.isActive());
        product.setCategory(category);

        if (replaceImages) {
            product.getImages().clear();
            for (ProductImage image : newImages) {
                image.setProduct(product);
                product.getImages().add(image);
            }
        }

        ProductResponse response;
        try {
            response = productMapper.toResponse(productRepository.save(product));
        } catch (RuntimeException e) {
            deleteAssets(uploadedIds);
            throw e;
        }

        deleteAssets(oldIds);
        return response;
    }

    @CacheEvict(value = "products", allEntries = true)
    @Transactional
    @Override
    public void deleteProduct(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ProductNotFoundException.byId(productId));

        product.setDeletedAt(Instant.now());
        productRepository.save(product);
    }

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

    /** Clamps the size, keeps only whitelisted sort properties, applies the default sort. */
    private static Pageable sanitize(Pageable pageable) {
        List<Sort.Order> orders = pageable.getSort().stream()
                .filter(o -> SORTABLE.contains(o.getProperty()))
                .toList();
        Sort sort = orders.isEmpty() ? DEFAULT_SORT : Sort.by(orders);
        return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE), sort);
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

    /** A file together with the metadata that applies to it. */
    private record ImagePlan(MultipartFile file, boolean primary, int sortOrder) {
    }

    /**
     * Validates every file and the metadata BEFORE anything is uploaded, so a bad
     * request never leaves orphaned assets. Returns the final plan (exactly one
     * primary when there is at least one image).
     */
    private List<ImagePlan> planImages(List<MultipartFile> files, List<ProductImageRequest> metadata) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }

        files.forEach(ImageValidator::validate);

        List<ImagePlan> plan = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            ProductImageRequest meta = (metadata != null && i < metadata.size()) ? metadata.get(i) : null;
            boolean primary = meta != null && Boolean.TRUE.equals(meta.isPrimary());
            int sortOrder = (meta != null && meta.sortOrder() != null) ? meta.sortOrder() : i;
            plan.add(new ImagePlan(files.get(i), primary, sortOrder));
        }

        long primaries = plan.stream().filter(ImagePlan::primary).count();
        if (primaries > 1) {
            throw ArtelierException.badRequest("Only one image can be the primary one");
        }
        if (primaries == 0) {
            ImagePlan first = plan.getFirst();
            plan.set(0, new ImagePlan(first.file(), true, first.sortOrder()));
        }
        return plan;
    }

    private void attachImages(Product product, List<ImagePlan> plan, List<String> uploadedIds) {
        for (ImagePlan p : plan) {
            ProductImage image = upload(p, uploadedIds);
            image.setProduct(product);
            product.getImages().add(image);
        }
    }

    private ProductImage upload(ImagePlan plan, List<String> uploadedIds) {
        CloudinaryUploadResponse uploaded = cloudinaryService.upload(plan.file());
        uploadedIds.add(uploaded.getPublicId());

        ProductImage image = new ProductImage();
        image.setUrl(uploaded.getSecureUrl());
        image.setCloudinaryId(uploaded.getPublicId());
        image.setIsPrimary(plan.primary());
        image.setSortOrder(plan.sortOrder());
        return image;
    }

    private void deleteAssets(List<String> publicIds) {
        for (String publicId : publicIds) {
            try {
                cloudinaryService.delete(publicId, CloudinaryService.RESOURCE_IMAGE);
            } catch (RuntimeException e) {
                log.warn("Could not delete Cloudinary asset {}", publicId, e);
            }
        }
    }

    /**
     * Transliterates accents, lowercases and collapses every run of non
     * alphanumeric characters into a single hyphen, without edge hyphens.
     *
     * @throws ArtelierException (400) if nothing sluggable is left
     */
    private static String baseSlug(String name) {
        String normalized = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", SLUG_SEPARATOR)
                .replaceAll("^-+|-+$", "");

        if (normalized.isEmpty()) {
            throw ArtelierException.badRequest("The product name must contain letters or digits");
        }
        return normalized;
    }

    /** Keeps the current slug when it already stands for the same base (base or base-N). */
    private String keepOrGenerateSlug(String currentSlug, String base) {
        if (currentSlug != null
                && (currentSlug.equals(base)
                || currentSlug.matches(java.util.regex.Pattern.quote(base) + "-\\d+"))) {
            return currentSlug;
        }
        return uniqueSlug(base);
    }

    private String uniqueSlug(String base) {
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