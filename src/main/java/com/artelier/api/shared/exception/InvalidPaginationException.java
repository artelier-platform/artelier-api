package com.artelier.api.shared.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a pagination request contains invalid parameters.
 *
 * <p>This exception is raised when either the page index or the page size
 * does not satisfy the contract expected by paginated endpoints:</p>
 *
 * <ul>
 *     <li>{@code page} must be greater than or equal to {@code 0}</li>
 *     <li>{@code size} must be strictly greater than {@code 0}</li>
 * </ul>
 *
 * <p>It extends {@link ArtelierException} so it is automatically handled by the
 * centralized {@code GlobalExceptionHandler} and mapped to
 * {@link HttpStatus#BAD_REQUEST} (HTTP 400), producing a standardized error
 * response consistent with the rest of the API.</p>
 *
 * @see ArtelierException
 * @see HttpStatus#BAD_REQUEST
 */
@Getter
public class InvalidPaginationException extends ArtelierException {

    /**
     * Default human-readable message used when no pagination values are provided.
     */
    private static final String DEFAULT_MESSAGE =
            "Page index must be >= 0 and size must be > 0";

    /**
     * The requested page index, when provided; {@code null} otherwise.
     */
    private final Integer page;

    /**
     * The requested page size, when provided; {@code null} otherwise.
     */
    private final Integer size;

    /**
     * Creates an {@code InvalidPaginationException} with the default message
     * and HTTP status {@link HttpStatus#BAD_REQUEST}.
     *
     * @return a new {@code InvalidPaginationException} with HTTP 400
     */
    public static InvalidPaginationException invalid() {
        return new InvalidPaginationException(DEFAULT_MESSAGE, null, null);
    }

    /**
     * Creates an {@code InvalidPaginationException} including the offending
     * pagination values in the error message, which helps clients debug the request.
     *
     * @param page the requested page index; expected to be {@code >= 0}
     * @param size the requested page size; expected to be {@code > 0}
     * @return a new {@code InvalidPaginationException} with HTTP 400
     */
    public static InvalidPaginationException of(int page, int size) {
        String message = String.format(
                "Invalid pagination: page=%d (must be >= 0), size=%d (must be > 0)",
                page,
                size
        );
        return new InvalidPaginationException(message, page, size);
    }

    /**
     * Creates an {@code InvalidPaginationException} with a custom message
     * and HTTP status {@link HttpStatus#BAD_REQUEST}.
     *
     * @param message the detail message explaining the reason for the exception
     * @return a new {@code InvalidPaginationException} with HTTP 400
     */
    public static InvalidPaginationException withMessage(String message) {
        return new InvalidPaginationException(message, null, null);
    }

    /**
     * Creates a new {@code InvalidPaginationException} with the given message
     * and optional offending pagination parameters.
     *
     * @param message the detail message explaining the reason for the exception
     * @param page    the requested page index, or {@code null} when not applicable
     * @param size    the requested page size, or {@code null} when not applicable
     */
    private InvalidPaginationException(String message, Integer page, Integer size) {
        super(message, HttpStatus.BAD_REQUEST);
        this.page = page;
        this.size = size;
    }
}