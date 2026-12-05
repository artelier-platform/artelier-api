package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Exception thrown when a category cannot be located by its identifier during
 * catalog operations.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.
 * The offending category identifier is exposed via Lombok {@code @Getter}
 * ({@link #getCategoryId()}) so loggers and error trackers can correlate the
 * failure with the request.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
@Getter
public class CategoryNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The category identifier that did not match any record.
     */
    private final UUID categoryId;

    /**
     * Creates a {@code CategoryNotFoundException} for a missing category identifier.
     *
     * @param categoryId the identifier that did not match any record;
     *                   must not be {@code null}
     * @return a new {@code CategoryNotFoundException} with HTTP 404
     */
    public static CategoryNotFoundException byId(UUID categoryId) {
        return new CategoryNotFoundException(categoryId, null);
    }

    /**
     * Creates a {@code CategoryNotFoundException} for a missing category identifier,
     * chaining an underlying cause.
     *
     * @param categoryId the identifier that did not match any record;
     *                   must not be {@code null}
     * @param cause      the underlying cause; may be {@code null}
     * @return a new {@code CategoryNotFoundException} with HTTP 404
     */
    public static CategoryNotFoundException byId(UUID categoryId, Throwable cause) {
        return new CategoryNotFoundException(categoryId, cause);
    }

    /**
     * Creates a new {@code CategoryNotFoundException} for the given category.
     *
     * @param categoryId the identifier that did not match any record;
     *                   must not be {@code null}
     * @param cause      the underlying cause; may be {@code null}
     */
    private CategoryNotFoundException(UUID categoryId, Throwable cause) {
        super("Category not found: " + categoryId, HttpStatus.NOT_FOUND, cause);
        this.categoryId = categoryId;
    }
}