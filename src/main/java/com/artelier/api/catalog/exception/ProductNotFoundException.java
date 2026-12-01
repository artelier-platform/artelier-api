package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a product cannot be located by its identifier or slug
 * during catalog operations.
 *
 * <p>Semantically distinct from a generic {@link ArtelierException#notFound(String)}
 * because callers can inspect the offending identifier through the accessors
 * exposed by this class, which is useful for logging and debugging. The global
 * exception handler translates it into a {@code 404 Not Found} response using
 * the {@link HttpStatus#NOT_FOUND} status carried by the parent class.</p>
 *
 * <p>Two factory methods are provided to cover the two lookup strategies used
 * across the catalog domain:</p>
 * <ul>
 *   <li>{@link #byId(UUID)} — used by write operations that resolve a product
 *       from an identifier supplied by an administrator.</li>
 *   <li>{@link #bySlug(String)} — used by the public read endpoint that resolves
 *       a product from its URL-friendly slug.</li>
 * </ul>
 *
 * @see ArtelierException
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
public class ProductNotFoundException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * The identifier used in the lookup when it was an id; {@code null} otherwise.
     */
    private final UUID productId;

    /**
     * The identifier used in the lookup when it was a slug; {@code null} otherwise.
     */
    private final String slug;

    /**
     * Internal constructor shared by the factory methods.
     *
     * @param message   the human-readable error message
     * @param productId the offending product identifier, or {@code null}
     * @param slug      the offending product slug, or {@code null}
     */
    private ProductNotFoundException(String message, UUID productId, String slug) {
        super(message, HttpStatus.NOT_FOUND);
        this.productId = productId;
        this.slug = slug;
    }

    /**
     * Creates an exception for a lookup by product identifier.
     *
     * @param productId the product identifier that did not match any record;
     *                  must not be {@code null}
     * @return a new exception with status {@link HttpStatus#NOT_FOUND}
     */
    public static ProductNotFoundException byId(UUID productId) {
        return new ProductNotFoundException(
                "Product not found: " + productId,
                productId,
                null
        );
    }

    /**
     * Creates an exception for a lookup by product slug.
     *
     * @param slug the slug that did not match any record; must not be {@code null}
     * @return a new exception with status {@link HttpStatus#NOT_FOUND}
     */
    public static ProductNotFoundException bySlug(String slug) {
        return new ProductNotFoundException(
                "Product not found for slug: " + slug,
                null,
                slug
        );
    }

    /**
     * Returns the offending product identifier, when the lookup was by id.
     *
     * @return the product identifier, or {@code null}
     */
    public UUID getProductId() {
        return productId;
    }

    /**
     * Returns the offending product slug, when the lookup was by slug.
     *
     * @return the product slug, or {@code null}
     */
    public String getSlug() {
        return slug;
    }
}