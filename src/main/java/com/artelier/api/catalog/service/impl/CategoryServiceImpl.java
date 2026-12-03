package com.artelier.api.catalog.service.impl;

import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.exception.DuplicateSlugException;
import com.artelier.api.catalog.mapper.CategoryMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.service.CategoryService;
import lombok.AllArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Default {@link CategoryService} implementation.
 *
 * <p>Enforces slug uniqueness on creation and relies on MapStruct to convert
 * entities to DTOs. Read operations are annotated
 * {@code @Transactional(readOnly = true)} to keep sessions scoped to the call.</p>
 *
 * <p>Slug uniqueness violations are reported through
 * {@link DuplicateSlugException}, which carries the offending slug and maps to
 * HTTP {@code 409 Conflict} via the global exception handler.</p>
 *
 * @see CategoryService
 */
@AllArgsConstructor
@Service
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> getAll() {
        return categoryRepository.findAll()
                .stream()
                .map(categoryMapper::toResponse)
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * @throws DuplicateSlugException if the slug is already in use
     */
    @Override
    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        if (categoryRepository.existsBySlug(request.slug())) {
            throw new DuplicateSlugException(request.slug());
        }

        Category category = new Category();
        category.setName(request.name());
        category.setSlug(request.slug());
        category.setDescription(request.description());

        try {
            return categoryMapper.toResponse(categoryRepository.save(category));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateSlugException(request.slug());
        }
    }
}