package com.artelier.api.catalog.repository;

import com.artelier.api.catalog.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Product} entities.
 *
 * <p>All queries respect the {@code @SQLRestriction("deleted_at IS NULL")}
 * declared on {@link Product}, so soft-deleted products are transparently
 * excluded from every result.</p>
 *
 * @see Product
 */
@Repository
public interface ProductRepository extends JpaRepository<Product, UUID> {

    /**
     * Returns a page of products filtered by category.
     *
     * @param categoryId the category identifier
     * @param pageable   pagination and sorting
     * @return the page of matching products
     */
    Page<Product> findByCategoryId(UUID categoryId, Pageable pageable);

    /**
     * Finds a product by its URL-friendly slug.
     *
     * @param slug the slug to look up
     * @return the product, or {@link Optional#empty()}
     */
    Optional<Product> findBySlug(String slug);

    /**
     * Returns whether a product with the given slug already exists.
     *
     * @param slug the slug to check
     * @return {@code true} if a product with the slug exists
     */
    boolean existsBySlug(String slug);

    /**
     * Counts the active products in the catalog.
     *
     * @return the number of active products
     */
    long countByIsActiveTrue();
}