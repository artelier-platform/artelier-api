package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for category management.
 *
 * @see com.artelier.api.catalog.service.impl.CategoryServiceImpl
 */
public interface CategoryService {

    /**
     * Returns every category in the catalog.
     *
     * @return the list of categories; never {@code null}, possibly empty
     */
    List<CategoryResponse> getAll();

    /**
     * Creates a new category.
     *
     * @param request the category payload; must not be {@code null}
     * @return the created category
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 409 Conflict} if the slug is already in use
     */
    CategoryResponse create(CategoryRequest request);

    /**
     * Updates the category identified by {@code id} with the data in {@code request}.
     *
     * <p>Only the fields provided in {@code request} are applied; the category
     * identity and creation metadata are preserved.</p>
     *
     * @param id      the unique identifier of the category to update; must not be {@code null}
     * @param request the new category payload; must not be {@code null}
     * @return the updated category
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 404 Not Found} if no category exists with the given {@code id},
     *         or {@code 409 Conflict} if the new slug is already used by another category
     */
    CategoryResponse update(UUID id, CategoryRequest request);

    /**
     * Deletes the category identified by {@code id}.
     *
     * <p>Deletion is only allowed when the category has no associated products;
     * otherwise the call fails without removing anything.</p>
     *
     * @param id the unique identifier of the category to delete; must not be {@code null}
     * @throws com.artelier.api.shared.exception.ArtelierException with
     *         {@code 404 Not Found} if no category exists with the given {@code id},
     *         or {@code 409 Conflict} if the category still has products associated
     */
    void delete(UUID id);
}