package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a product slug is already in use and the uniqueness
 * invariant of the catalog would be violated.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler.
 * Distinct from a generic {@link ArtelierException#conflict(String)} so callers
 * can inspect the offending slug via Lombok {@code @Getter}
 * ({@link #getSlug()}) and produce a targeted error message or telemetry
 * event.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.catalog.service.impl.CategoryServiceImpl
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
@Getter
public class DuplicateSlugException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The slug that was already present in the database.
     */
    private final String slug;

    /**
     * Creates a {@code DuplicateSlugException} for the specified slug.
     *
     * @param slug the slug that was already in use; must not be {@code null}
     * @return a new {@code DuplicateSlugException} with HTTP 409
     */
    public static DuplicateSlugException of(String slug) {
        return new DuplicateSlugException(slug, null);
    }

    /**
     * Creates a {@code DuplicateSlugException} for the specified slug,
     * chaining an underlying cause.
     *
     * @param slug  the slug that was already in use; must not be {@code null}
     * @param cause the underlying cause; may be {@code null}
     * @return a new {@code DuplicateSlugException} with HTTP 409
     */
    public static DuplicateSlugException of(String slug, Throwable cause) {
        return new DuplicateSlugException(slug, cause);
    }

    /**
     * Creates a new {@code DuplicateSlugException}.
     *
     * @param slug  the slug that was already in use; must not be {@code null}
     * @param cause the underlying cause; may be {@code null}
     */
    private DuplicateSlugException(String slug, Throwable cause) {
        super("Slug already in use: " + slug, HttpStatus.CONFLICT, cause);
        this.slug = slug;
    }
}