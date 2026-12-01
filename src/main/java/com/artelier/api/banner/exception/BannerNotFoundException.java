package com.artelier.api.banner.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Exception thrown when a banner cannot be located by its identifier.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.
 * The offending banner identifier is exposed through {@link #getBannerId()} so
 * loggers and error trackers can correlate the failure with the request.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.banner.service.impl.BannerServiceImpl
 */
@Getter
public class BannerNotFoundException extends ArtelierException {

    private static final long serialVersionUID = 1L;

    /**
     * The banner identifier that did not match any record.
     */
    private final UUID bannerId;

    /**
     * Creates a new {@code BannerNotFoundException} for the given banner.
     *
     * @param bannerId the identifier that did not match any record;
     *                 must not be {@code null}
     */
    public BannerNotFoundException(UUID bannerId) {
        super("Banner not found: " + bannerId, HttpStatus.NOT_FOUND);
        this.bannerId = bannerId;
    }
}