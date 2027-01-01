package com.artelier.api.catalog.service.impl;

import static com.artelier.api.shared.web.PageUtils.sanitize;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import com.artelier.api.shared.web.PageUtils;
import com.artelier.api.shared.util.Arguments;
import com.artelier.api.catalog.repository.CategorySpecs;
import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.exception.CategoryHasProductsException;
import com.artelier.api.catalog.exception.CategoryNotFoundException;
import com.artelier.api.catalog.exception.DuplicateSlugException;
import com.artelier.api.catalog.mapper.CategoryMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.CategoryService;
import lombok.AllArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.artelier.api.shared.util.SlugUtils.baseSlug;

/**
 * Default {@link CategoryService} implementation.
 *
 * <p>Derives slugs from the category name via {@code baseSlug}, enforces slug
 * uniqueness on creation and updates, guards deletion when categories still
 * contain products, and relies on MapStruct to convert entities to DTOs. Read
 * operations are annotated {@code @Transactional(readOnly = true)} to keep
 * sessions scoped to the call.</p>
 *
 * <p>Slug uniqueness violations are reported through
 * {@link DuplicateSlugException}, which carries the offending slug and maps to
 * HTTP {@code 409 Conflict} via the global exception handler.</p>
 *
 * @see CategoryService
 */
@AllArgsConstructor
@Service
@Transactional
public class CategoryServiceImpl implements CategoryService {

    /** Sortable by {@code name} or {@code createdAt}, by name by default, up to 100 per page. */
    private static final PageUtils.PagePolicy PAGE_POLICY = new PageUtils.PagePolicy(
            Set.of("name", "createdAt"),
            Sort.by("name"),
            100
    );

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;
    private final ProductRepository productRepository;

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
     */
    @Override
    @Transactional(readOnly = true)
    public Page<CategoryResponse> search(String search, Pageable pageable) {
        Arguments.requireNonNull(pageable, "pageable");

        return categoryRepository.findAll(CategorySpecs.nameContains(search), sanitize(pageable, PAGE_POLICY))
                .map(categoryMapper::toResponse);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Generates a base slug from {@code request.name()} and validates that it
     * is not already in use before persisting. Because the existence check and
     * the insert are not atomic, a unique-constraint violation raised by the
     * database during the insert is translated into the same
     * {@link DuplicateSlugException}, so concurrent creations of the same slug
     * always fail with a consistent error.</p>
     *
     * @throws DuplicateSlugException if the derived slug is already in use
     */
    @Override
    public CategoryResponse create(CategoryRequest request) {
        String slug = baseSlug(request.name());

        if (categoryRepository.existsBySlug(slug)) {
            throw DuplicateSlugException.of(slug);
        }

        try {
            Category saved = categoryRepository.save(categoryMapper.toEntity(request, slug));
            return categoryMapper.toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            throw DuplicateSlugException.of(slug);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Finds the target category by ID, derives a slug from
     * {@code request.name()}, checks slug uniqueness only when the slug is
     * changing, applies the request fields and derived slug via MapStruct, and
     * forces a {@code flush()} so database constraint violations surface before
     * the transaction commits.</p>
     *
     * @throws CategoryNotFoundException if no category exists with the given {@code id}
     * @throws DuplicateSlugException    if the derived slug is already used by another category
     */
    @Override
    public CategoryResponse update(UUID id, CategoryRequest request) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> CategoryNotFoundException.byId(id));

        String slug = baseSlug(request.name());

        if (!category.getSlug().equals(slug) && categoryRepository.existsBySlug(slug)) {
            throw DuplicateSlugException.of(slug);
        }

        try {
            categoryMapper.updateEntity(request, slug, category);
            categoryRepository.flush();
            return categoryMapper.toResponse(category);
        } catch (DataIntegrityViolationException e) {
            throw DuplicateSlugException.of(slug);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Rejects deletion if the category still has associated products so
     * catalog items are not left orphaned or deleted unintentionally.</p>
     *
     * @throws CategoryNotFoundException    if no category exists with the given {@code id}
     * @throws CategoryHasProductsException if the category has one or more associated products
     */
    @Override
    public void delete(UUID id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> CategoryNotFoundException.byId(id));

        long productCount = productRepository.countByCategoryId(id);
        if (productCount > 0) {
            throw CategoryHasProductsException.of(id, productCount);
        }

        categoryRepository.delete(category);
    }
}