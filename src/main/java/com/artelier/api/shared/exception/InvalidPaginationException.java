package com.artelier.api.shared.exception;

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
public class InvalidPaginationException extends ArtelierException {

    /**
     * Default human-readable message used when no pagination values are provided.
     */
    private static final String DEFAULT_MESSAGE =
            "Page index must be >= 0 and size must be > 0";

    /**
     * Constructs a new {@code InvalidPaginationException} with the default message
     * and HTTP status {@link HttpStatus#BAD_REQUEST}.
     */
    public InvalidPaginationException() {
        super(DEFAULT_MESSAGE, HttpStatus.BAD_REQUEST);
    }

    /**
     * Constructs a new {@code InvalidPaginationException} including the offending
     * pagination values in the error message, which helps clients debug the request.
     *
     * @param page the requested page index; expected to be {@code >= 0}
     * @param size the requested page size; expected to be {@code > 0}
     */
    public InvalidPaginationException(int page, int size) {
        super(
                String.format(
                        "Invalid pagination: page=%d (must be >= 0), size=%d (must be > 0)",
                        page,
                        size
                ),
                HttpStatus.BAD_REQUEST
        );
    }

    /**
     * Constructs a new {@code InvalidPaginationException} with a custom message
     * and HTTP status {@link HttpStatus#BAD_REQUEST}.
     *
     * <p>Useful when the caller wants to provide additional context about the
     * validation failure (e.g., which query parameter was rejected).</p>
     *
     * @param message the detail message explaining the reason for the exception
     */
    public InvalidPaginationException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}