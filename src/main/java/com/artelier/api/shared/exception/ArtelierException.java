package com.artelier.api.shared.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for handling application-specific errors
 * within the Artelier application.
 *
 * <p>Encapsulates an HTTP status code alongside the error message
 * to support centralized exception handling (e.g., via {@code @RestControllerAdvice}).</p>
 */
@Getter
public class ArtelierException extends RuntimeException {

    /**
     * The HTTP status code associated with this exception.
     */
    private final HttpStatus status;

    /**
     * Constructs a new {@code ArtelierException} with the specified
     * detail message and HTTP status.
     *
     * @param message the detail message
     * @param status the associated HTTP status
     */
    public ArtelierException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    /**
     * Constructs a new {@code ArtelierException} with the specified
     * detail message, HTTP status, and underlying cause.
     *
     * @param message the detail message
     * @param status the associated HTTP status
     * @param cause the underlying cause; may be {@code null}
     */
    public ArtelierException(String message, HttpStatus status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    // --- NOT FOUND (404) ---

    /**
     * Creates an {@code ArtelierException} with HTTP status {@code 404 Not Found}.
     *
     * @param message the detail message describing the missing resource
     * @return a new {@code ArtelierException} with {@link HttpStatus#NOT_FOUND}
     */
    public static ArtelierException notFound(String message) {
        return new ArtelierException(message, HttpStatus.NOT_FOUND);
    }

    // --- UNAUTHORIZED (401) ---

    /**
     * Creates an {@code ArtelierException} with HTTP status {@code 401 Unauthorized}.
     *
     * @param message the detail message describing the authentication error
     * @return a new {@code ArtelierException} with {@link HttpStatus#UNAUTHORIZED}
     */
    public static ArtelierException unauthorized(String message) {
        return new ArtelierException(message, HttpStatus.UNAUTHORIZED);
    }

    // --- CONFLICT (409) ---

    /**
     * Creates an {@code ArtelierException} with HTTP status {@code 409 Conflict}.
     *
     * @param message the detail message describing the resource or state conflict
     * @return a new {@code ArtelierException} with {@link HttpStatus#CONFLICT}
     */
    public static ArtelierException conflict(String message) {
        return new ArtelierException(message, HttpStatus.CONFLICT);
    }

    // --- BAD REQUEST (400) ---

    /**
     * Creates an {@code ArtelierException} with HTTP status {@code 400 Bad Request}.
     *
     * @param message the detail message describing the invalid request
     * @return a new {@code ArtelierException} with {@link HttpStatus#BAD_REQUEST}
     */
    public static ArtelierException badRequest(String message) {
        return new ArtelierException(message, HttpStatus.BAD_REQUEST);
    }

    // --- FORBIDDEN (403) ---

    /**
     * Creates an {@code ArtelierException} with HTTP status {@code 403 Forbidden}.
     *
     * @param message the detail message describing the access denial
     * @return a new {@code ArtelierException} with {@link HttpStatus#FORBIDDEN}
     */
    public static ArtelierException forbidden(String message) {
        return new ArtelierException(message, HttpStatus.FORBIDDEN);
    }

    // --- INTERNAL SERVER ERROR (500) ---

    /**
     * Creates an {@code ArtelierException} with HTTP status {@code 500 Internal Server Error}.
     *
     * @param message the detail message describing the internal server error
     * @return a new {@code ArtelierException} with {@link HttpStatus#INTERNAL_SERVER_ERROR}
     */
    public static ArtelierException internalServerError(String message) {
        return new ArtelierException(
                message,
                HttpStatus.INTERNAL_SERVER_ERROR
        );
    }
}