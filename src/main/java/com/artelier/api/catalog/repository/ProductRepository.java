package com.artelier.api.catalog.repository;

import com.artelier.api.catalog.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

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
@SuppressWarnings("unused")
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

    /**
     * Returns a page of active (non-deleted) products.
     *
     * <p>Soft-deleted products are excluded by the {@code @SQLRestriction} declared
     * on {@link Product}, so this method only needs to filter on {@code isActive}.
     * The result is intended to be consumed by the public catalog listing, where
     * inactive products are not visible.</p>
     *
     * @param pageable pagination and sorting; must not be {@code null}
     * @return the page of active products; never {@code null}
     * @see Product#getIsActive()
     */
    Page<Product> findByIsActiveTrue(Pageable pageable);

    /**
     * Returns a page of active (non-deleted) products belonging to the given
     * category.
     *
     * <p>Used by the public catalog listing when filtered by category. Both
     * conditions are applied in the database: {@code category_id = ?} and
     * {@code is_active = true}. Soft-deleted products are additionally excluded
     * by the {@code @SQLRestriction} declared on {@link Product}.</p>
     *
     * @param categoryId the category identifier; must not be {@code null}
     * @param pageable   pagination and sorting; must not be {@code null}
     * @return the page of matching active products; never {@code null}
     * @see Product#getIsActive()
     * @see Product#getCategory()
     */
    Page<Product> findByCategoryIdAndIsActiveTrue(UUID categoryId, Pageable pageable);

    /**
     * Counts the non-deleted products belonging to the given category.
     *
     * @param categoryId the category identifier; must not be {@code null}
     * @return the number of products in the category
     */
    long countByCategoryId(UUID categoryId);
}