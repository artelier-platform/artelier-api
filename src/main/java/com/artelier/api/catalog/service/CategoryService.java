package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;

import java.util.List;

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
}