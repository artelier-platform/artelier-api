package com.artelier.api.catalog.repository;

import com.artelier.api.catalog.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Category} entities.
 *
 * @see Category
 */
@Repository
public interface CategoryRepository extends JpaRepository<Category, UUID>, JpaSpecificationExecutor<Category> {

    /**
     * Returns whether a category with the given slug already exists.
     *
     * <p>Used to enforce slug uniqueness when creating a category.</p>
     *
     * @param slug the slug to check; must not be {@code null}
     * @return {@code true} if a category with the slug exists
     */
    boolean existsBySlug(String slug);
}