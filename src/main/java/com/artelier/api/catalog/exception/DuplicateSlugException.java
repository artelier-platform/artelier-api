package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a product slug is already in use and the uniqueness
 * invariant of the catalog would be violated.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler.
 * Distinct from a generic {@link ArtelierException#conflict(String)} so callers
 * can inspect the offending slug through {@link #getSlug()} and produce a
 * targeted error message or telemetry event.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.catalog.service.impl.CategoryServiceImpl
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
public class DuplicateSlugException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * The slug that was already present in the database.
     */
    private final String slug;

    /**
     * Creates a new {@code DuplicateSlugException}.
     *
     * @param slug the slug that was already in use; must not be {@code null}
     */
    public DuplicateSlugException(String slug) {
        super("Slug already in use: " + slug, HttpStatus.CONFLICT);
        this.slug = slug;
    }

    /**
     * Returns the slug that caused the conflict.
     *
     * @return the conflicting slug
     */
    public String getSlug() {
        return slug;
    }
}