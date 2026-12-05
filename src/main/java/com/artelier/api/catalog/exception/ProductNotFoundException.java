package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Exception thrown when a product cannot be located by its identifier or slug
 * during catalog operations.
 *
 * <p>Semantically distinct from a generic {@link ArtelierException#notFound(String)}
 * because callers can inspect the offending identifier through Lombok
 * {@code @Getter} accessors ({@link #getProductId()} and {@link #getSlug()}),
 * which is useful for logging and debugging. The global exception handler
 * translates it into a {@code 404 Not Found} response using the
 * {@link HttpStatus#NOT_FOUND} status carried by the parent class.</p>
 *
 * <p>Factory methods are provided to cover the two lookup strategies used
 * across the catalog domain, with optional cause chaining:</p>
 * <ul>
 *   <li>{@link #byId(UUID)} / {@link #byId(UUID, Throwable)} — used by write
 *       operations that resolve a product from an identifier supplied by an
 *       administrator.</li>
 *   <li>{@link #bySlug(String)} / {@link #bySlug(String, Throwable)} — used by
 *       the public read endpoint that resolves a product from its URL-friendly
 *       slug.</li>
 * </ul>
 *
 * @see ArtelierException
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
@Getter
public class ProductNotFoundException extends ArtelierException {

    @Serial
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
                null,
                null
        );
    }

    /**
     * Creates an exception for a lookup by product identifier, chaining an
     * underlying cause.
     *
     * @param productId the product identifier that did not match any record;
     *                  must not be {@code null}
     * @param cause     the underlying cause; may be {@code null}
     * @return a new exception with status {@link HttpStatus#NOT_FOUND}
     */
    public static ProductNotFoundException byId(UUID productId, Throwable cause) {
        return new ProductNotFoundException(
                "Product not found: " + productId,
                productId,
                null,
                cause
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
                slug,
                null
        );
    }

    /**
     * Creates an exception for a lookup by product slug, chaining an underlying
     * cause.
     *
     * @param slug  the slug that did not match any record; must not be {@code null}
     * @param cause the underlying cause; may be {@code null}
     * @return a new exception with status {@link HttpStatus#NOT_FOUND}
     */
    public static ProductNotFoundException bySlug(String slug, Throwable cause) {
        return new ProductNotFoundException(
                "Product not found for slug: " + slug,
                null,
                slug,
                cause
        );
    }

    /**
     * Private constructor shared by the static factory methods.
     *
     * @param message   the human-readable error message
     * @param productId the offending product identifier, or {@code null}
     * @param slug      the offending product slug, or {@code null}
     * @param cause     the underlying cause, or {@code null}
     */
    private ProductNotFoundException(
            String message,
            UUID productId,
            String slug,
            Throwable cause
    ) {
        super(message, HttpStatus.NOT_FOUND, cause);
        this.productId = productId;
        this.slug = slug;
    }
}