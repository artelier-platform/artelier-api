package com.artelier.api.banner.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a requested position for a banner item is out of range.
 *
 * <p>Translated to HTTP {@code 400 Bad Request} by the global exception handler.
 * Covers two related operations:</p>
 * <ul>
 *   <li><b>Moving</b> an existing item: the target order must be between
 *       {@code 1} and {@code totalItems}.</li>
 *   <li><b>Inserting</b> a new item: the target order must be between
 *       {@code 1} and {@code totalItems + 1}.</li>
 * </ul>
 *
 * <p>The exception distinguishes both cases through {@link #getMaxAllowed()}
 * and {@link #getRequested()}, so the caller can craft a precise error message
 * if needed.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.banner.service.impl.BannerServiceImpl
 */
@Getter
public class BannerItemOrderOutOfRangeException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * The position that was requested by the caller.
     */
    private final int requested;

    /**
     * The maximum allowed position for this operation.
     */
    private final int maxAllowed;

    /**
     * Creates a new {@code BannerItemOrderOutOfRangeException}.
     *
     * @param requested  the position requested by the caller
     * @param maxAllowed the maximum valid position for the operation
     */
    public BannerItemOrderOutOfRangeException(int requested, int maxAllowed) {
        super(
                "Order must be between 1 and " + maxAllowed + " (requested: " + requested + ")",
                HttpStatus.BAD_REQUEST
        );
        this.requested = requested;
        this.maxAllowed = maxAllowed;
    }
}