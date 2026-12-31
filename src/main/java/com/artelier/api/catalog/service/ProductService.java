package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductRequest;
import com.artelier.api.catalog.dto.response.ProductResponse;
import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for product catalog management.
 *
 * <p>Reads are cached; writes evict the {@code products} cache. Image uploads
 * are delegated to {@link com.artelier.api.integration.cloudinary.service.CloudinaryService}.</p>
 *
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
public interface ProductService {

    /**
     * Returns a page of products, optionally filtered by category.
     *
     * @param categoryId optional category filter; may be {@code null}
     * @param pageable   pagination and sorting; must not be {@code null}
     * @return the page of products
     */
    Page<ProductResponse> getAllProducts(UUID categoryId, Pageable pageable);

    /**
     * Returns a product by id.
     *
     * @param id the id to look up; must not be {@code null}
     * @return the matching product
     * @throws ArtelierException with
     *         {@code 404 Not Found} if no product matches the id
     */
    ProductResponse getById(UUID id);

    /**
     * Creates a product and uploads the provided images to Cloudinary.
     *
     * @param request product data and image metadata (isPrimary, sortOrder)
     * @param images  binary files to upload, coordinated by index with
     *                {@code request.images()}
     * @return the created product
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 404 Not Found} if the category does not exist
     */
    ProductResponse createProduct(ProductRequest request, List<MultipartFile> images);

    /**
     * Updates an existing product.
     *
     * <p>Images are replaced only when {@code images} is non-empty; passing
     * {@code null} or an empty list leaves the existing images unchanged.</p>
     *
     * @param productId target product UUID; must not be {@code null}
     * @param request   updated product data plus optional image metadata
     * @param images    new files to upload; may be {@code null}
     * @return the updated product
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 404 Not Found} if the product or category does not exist
     */
    ProductResponse updateProduct(UUID productId, ProductRequest request, List<MultipartFile> images);

    /**
     * Soft-deletes a product by setting its {@code deletedAt} timestamp.
     *
     * @param productId the product to delete; must not be {@code null}
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 404 Not Found} if the product does not exist
     */
    void deleteProduct(UUID productId);

    /**
     * Toggles the {@code isActive} flag of a product.
     *
     * @param productId the product to toggle; must not be {@code null}
     * @return the updated product
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 404 Not Found} if the product does not exist
     */
    ProductResponse toggleActive(UUID productId);

    /**
     * Searches active products by name or slug, optionally filtered by category.
     *
     * @param term       search term; must not be {@code null} or blank
     * @param categoryId optional category identifier; may be {@code null}
     * @param pageable   pagination and sorting; must not be {@code null}
     * @return a page of matching products ordered by relevance
     */
    Page<ProductResponse> searchProducts(String term, UUID categoryId, Pageable pageable);
}