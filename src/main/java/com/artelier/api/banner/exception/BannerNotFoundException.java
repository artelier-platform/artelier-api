package com.artelier.api.banner.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Exception thrown when a banner cannot be located by its identifier.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.
 * The offending banner identifier is exposed via Lombok {@code @Getter}
 * ({@link #getBannerId()}) so loggers and error trackers can correlate the
 * failure with the request.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.banner.service.impl.BannerServiceImpl
 */
@Getter
public class BannerNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The banner identifier that did not match any record.
     */
    private final UUID bannerId;

    /**
     * Creates a {@code BannerNotFoundException} for a missing banner identifier.
     *
     * @param bannerId the identifier that did not match any record;
     *                 must not be {@code null}
     * @return a new {@code BannerNotFoundException} with HTTP 404
     */
    public static BannerNotFoundException byId(UUID bannerId) {
        return new BannerNotFoundException(bannerId, null);
    }

    /**
     * Creates a {@code BannerNotFoundException} for a missing banner identifier,
     * chaining an underlying cause.
     *
     * @param bannerId the identifier that did not match any record;
     *                 must not be {@code null}
     * @param cause    the underlying cause; may be {@code null}
     * @return a new {@code BannerNotFoundException} with HTTP 404
     */
    public static BannerNotFoundException byId(UUID bannerId, Throwable cause) {
        return new BannerNotFoundException(bannerId, cause);
    }

    /**
     * Creates a new {@code BannerNotFoundException} for the given banner.
     *
     * @param bannerId the identifier that did not match any record;
     *                 must not be {@code null}
     * @param cause    the underlying cause; may be {@code null}
     */
    private BannerNotFoundException(UUID bannerId, Throwable cause) {
        super("Banner not found: " + bannerId, HttpStatus.NOT_FOUND, cause);
        this.bannerId = bannerId;
    }
}