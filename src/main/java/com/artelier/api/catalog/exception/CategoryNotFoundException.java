package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a category cannot be located by its identifier during
 * catalog operations.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.
 * The offending category identifier is exposed through {@link #getCategoryId()}
 * so loggers and error trackers can correlate the failure with the request.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
public class CategoryNotFoundException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * The category identifier that did not match any record.
     */
    private final UUID categoryId;

    /**
     * Creates a new {@code CategoryNotFoundException} for the given category.
     *
     * @param categoryId the identifier that did not match any record;
     *                   must not be {@code null}
     */
    public CategoryNotFoundException(UUID categoryId) {
        super("Category not found: " + categoryId, HttpStatus.NOT_FOUND);
        this.categoryId = categoryId;
    }

    /**
     * Returns the offending category identifier.
     *
     * @return the category identifier
     */
    public UUID getCategoryId() {
        return categoryId;
    }
}