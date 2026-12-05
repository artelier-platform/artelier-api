package com.artelier.api.banner.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.UUID;

/**
 * Exception thrown when a banner item cannot be located inside a banner.
 *
 * <p>Translated to HTTP {@code 404 Not Found} by the global exception handler.
 * Both the owning banner and the missing item are exposed via Lombok
 * {@code @Getter} ({@link #getBannerId()} and {@link #getItemId()}) so callers
 * and telemetry can distinguish "banner missing" from "item missing inside an
 * existing banner".</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.banner.service.impl.BannerServiceImpl
 */
@Getter
public class BannerItemNotFoundException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The banner that was supposed to contain the item.
     */
    private final UUID bannerId;

    /**
     * The item identifier that did not match any item inside the banner.
     */
    private final UUID itemId;

    /**
     * Creates a {@code BannerItemNotFoundException} for a missing banner item
     * within the specified banner.
     *
     * @param bannerId the owning banner identifier; must not be {@code null}
     * @param itemId   the item identifier that did not match any record;
     *                 must not be {@code null}
     * @return a new {@code BannerItemNotFoundException} with HTTP 404
     */
    public static BannerItemNotFoundException of(UUID bannerId, UUID itemId) {
        return new BannerItemNotFoundException(bannerId, itemId, null);
    }

    /**
     * Creates a {@code BannerItemNotFoundException} for a missing banner item
     * within the specified banner, chaining an underlying cause.
     *
     * @param bannerId the owning banner identifier; must not be {@code null}
     * @param itemId   the item identifier that did not match any record;
     *                 must not be {@code null}
     * @param cause    the underlying cause; may be {@code null}
     * @return a new {@code BannerItemNotFoundException} with HTTP 404
     */
    public static BannerItemNotFoundException of(UUID bannerId, UUID itemId, Throwable cause) {
        return new BannerItemNotFoundException(bannerId, itemId, cause);
    }

    /**
     * Creates a new {@code BannerItemNotFoundException}.
     *
     * @param bannerId the owning banner identifier; must not be {@code null}
     * @param itemId   the item identifier that did not match any record;
     *                 must not be {@code null}
     * @param cause    the underlying cause; may be {@code null}
     */
    private BannerItemNotFoundException(UUID bannerId, UUID itemId, Throwable cause) {
        super(
                "Banner item not found: " + itemId + " in banner " + bannerId,
                HttpStatus.NOT_FOUND,
                cause
        );
        this.bannerId = bannerId;
        this.itemId = itemId;
    }
}