package com.artelier.api.catalog.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Exception thrown when a product image cannot be located during catalog operations.
 *
 * <p>Semantically distinct from a generic {@link ArtelierException#notFound(String)}
 * because callers can inspect the offending identifier through Lombok
 * {@code @Getter} accessors ({@link #getImageId()} and {@link #getCloudinaryId()}),
 * which is useful for logging and debugging. The global exception handler
 * translates it into a {@code 404 Not Found} response using the
 * {@link HttpStatus#NOT_FOUND} status carried by the parent class.</p>
 *
 * <p>Factory methods are provided to match the lookup strategies used across
 * image management flows:</p>
 * <ul>
 *   <li>{@link #byId(UUID)} — used when removing or referencing an image by its
 *       database identifier.</li>
 *   <li>{@link #byCloudinaryId(String)} — used when reconciling or looking up an
 *       image by its Cloudinary public ID.</li>
 * </ul>
 *
 * @see ArtelierException
 * @see ProductNotFoundException
 * @see com.artelier.api.catalog.service.impl.ProductServiceImpl
 */
@Getter
public class ProductImageNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The image identifier used in the lookup when it was a UUID; {@code null} otherwise.
     */
    private final UUID imageId;

    /**
     * The Cloudinary public identifier used in the lookup; {@code null} otherwise.
     */
    private final String cloudinaryId;

    /**
     * Creates an exception for a lookup by product image identifier.
     *
     * @param imageId the image identifier that did not match any record;
     *                must not be {@code null}
     * @return a new exception with status {@link HttpStatus#NOT_FOUND}
     */
    public static ProductImageNotFoundException byId(UUID imageId) {
        return new ProductImageNotFoundException(
                "Product image not found: " + imageId,
                imageId,
                null
        );
    }

    /**
     * Creates an exception for a lookup by Cloudinary public identifier.
     *
     * @param cloudinaryId the Cloudinary public ID that did not match any record;
     *                     must not be {@code null}
     * @return a new exception with status {@link HttpStatus#NOT_FOUND}
     */
    public static ProductImageNotFoundException byCloudinaryId(String cloudinaryId) {
        return new ProductImageNotFoundException(
                "Product image not found for Cloudinary ID: " + cloudinaryId,
                null,
                cloudinaryId
        );
    }

    /**
     * Private constructor shared by the static factory methods.
     *
     * @param message      the human-readable error message
     * @param imageId      the offending image identifier, or {@code null}
     * @param cloudinaryId the offending Cloudinary public ID, or {@code null}
     */
    private ProductImageNotFoundException(
            String message,
            UUID imageId,
            String cloudinaryId
    ) {
        super(message, HttpStatus.NOT_FOUND, null);
        this.imageId = imageId;
        this.cloudinaryId = cloudinaryId;
    }
}