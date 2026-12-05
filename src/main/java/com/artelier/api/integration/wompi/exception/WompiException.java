package com.artelier.api.integration.wompi.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a call to the Wompi payment gateway fails or returns
 * an unexpected error response.
 *
 * <p>Extends {@link ArtelierException} so the global exception handler
 * translates it into a consistent {@code AppResponse} payload. The
 * {@link #getWompiCode() wompiCode} carries the machine-readable error type
 * reported by Wompi (for example {@code INVALID_KEY}) so clients and operators
 * can distinguish Wompi-specific failure causes without parsing the message.</p>
 *
 * @see com.artelier.api.integration.wompi.config.WompiErrorDecoder
 */
@Getter
public class WompiException extends ArtelierException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Machine-readable error type returned by Wompi, or a synthetic value
     * (for example {@code INVALID_KEY}, {@code NOT_FOUND}, {@code UNKNOWN})
     * when the body could not be parsed.
     */
    private final String wompiCode;

    /**
     * Creates a {@code WompiException} with the given Wompi error code,
     * client-facing message, and HTTP status.
     *
     * @param wompiCode     machine-readable Wompi error code; must not be {@code null}
     * @param customMessage human-readable message surfaced to the client
     * @param status        HTTP status that should be returned to the caller
     * @return a new {@code WompiException}
     */
    public static WompiException of(String wompiCode, String customMessage, HttpStatus status) {
        return new WompiException(wompiCode, customMessage, status, null);
    }

    /**
     * Creates a {@code WompiException} with the given Wompi error code,
     * client-facing message, HTTP status, and underlying cause.
     *
     * @param wompiCode     machine-readable Wompi error code; must not be {@code null}
     * @param customMessage human-readable message surfaced to the client
     * @param status        HTTP status that should be returned to the caller
     * @param cause         the underlying cause; may be {@code null}
     * @return a new {@code WompiException}
     */
    public static WompiException of(
            String wompiCode,
            String customMessage,
            HttpStatus status,
            Throwable cause
    ) {
        return new WompiException(wompiCode, customMessage, status, cause);
    }

    /**
     * Creates a new {@code WompiException}.
     *
     * @param wompiCode     machine-readable Wompi error code; must not be {@code null}
     * @param customMessage human-readable message surfaced to the client
     * @param status        HTTP status that should be returned to the caller
     * @param cause         the underlying cause; may be {@code null}
     */
    private WompiException(
            String wompiCode,
            String customMessage,
            HttpStatus status,
            Throwable cause
    ) {
        super(customMessage, status, cause);
        this.wompiCode = wompiCode;
    }
}