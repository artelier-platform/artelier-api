package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Exception thrown when a category cannot be deleted because it still has
 * products associated with it.
 *
 * <p>Translated to HTTP {@code 409 Conflict} by the global exception handler:
 * the request is well-formed, but the current state of the catalog prevents
 * the operation. The offending category identifier and the number of associated
 * products are exposed via Lombok {@code @Getter} ({@link #getCategoryId()} and
 * {@link #getProductCount()}) so loggers, error trackers, and API clients can
 * understand why the deletion was rejected.</p>
 *
 * @see ArtelierException
 * @see CategoryNotFoundException
 * @see com.artelier.api.catalog.service.impl.CategoryServiceImpl
 */
@Getter
public class CategoryHasProductsException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The category identifier whose deletion was rejected.
     */
    private final UUID categoryId;

    /**
     * The number of products still associated with the category at the time
     * the deletion was attempted.
     */
    private final long productCount;

    /**
     * Creates a {@code CategoryHasProductsException} for a category that still
     * has associated products.
     *
     * @param categoryId   the identifier of the category whose deletion was rejected;
     *                     must not be {@code null}
     * @param productCount the number of products still associated with the category;
     *                     must be non-negative
     * @return a new {@code CategoryHasProductsException} with HTTP 409
     */
    public static CategoryHasProductsException of(UUID categoryId, long productCount) {
        return new CategoryHasProductsException(categoryId, productCount);
    }

    /**
     * Creates a new {@code CategoryHasProductsException} for the given category
     * and product count.
     *
     * @param categoryId   the identifier of the category whose deletion was rejected;
     *                     must not be {@code null}
     * @param productCount the number of products still associated with the category;
     *                     must be non-negative
     */
    private CategoryHasProductsException(UUID categoryId, long productCount) {
        super(
                String.format(
                        "Cannot delete category %s: %d product(s) are still associated with it",
                        categoryId, productCount),
                HttpStatus.CONFLICT,
                null);
        this.categoryId = categoryId;
        this.productCount = productCount;
    }
}