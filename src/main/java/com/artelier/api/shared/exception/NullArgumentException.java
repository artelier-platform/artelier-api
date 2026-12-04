package com.artelier.api.shared.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a required method argument is {@code null}.
 *
 * <p>Represents a <em>caller error</em>: the client or collaborator invoked an
 * operation without providing a mandatory value. It is mapped to
 * {@link HttpStatus#BAD_REQUEST} (HTTP 400) by the centralized
 * {@code GlobalExceptionHandler}, so it never reaches the client as a 500.</p>
 *
 * <p>It extends {@link IllegalArgumentException} so that:</p>
 * <ul>
 *     <li>existing assertions expecting {@code IllegalArgumentException} keep working;</li>
 *     <li>the exception is recognizable as a <em>caller error</em> (not a bug).</li>
 * </ul>
 *
 * <p>The HTTP status is exposed through {@link #getStatus()} so that a single
 * {@code @ExceptionHandler(IllegalArgumentException.class)} can resolve the
 * correct response without special-casing this subtype.</p>
 *
 * @see ArtelierException
 * @see HttpStatus#BAD_REQUEST
 */
public class NullArgumentException extends IllegalArgumentException {

    /**
     * The HTTP status associated with this exception (always {@link HttpStatus#BAD_REQUEST}).
     */
    @Getter
    private final HttpStatus status = HttpStatus.BAD_REQUEST;

    /**
     * The name of the argument that was {@code null}.
     */
    @Getter
    private final String argumentName;

    /**
     * Constructs a new {@code NullArgumentException} for the given argument name.
     *
     * @param argumentName the name of the argument that was {@code null}; used in the message
     */
    public NullArgumentException(String argumentName) {
        super(argumentName + " must not be null");
        this.argumentName = argumentName;
    }

    /**
     * Constructs a new {@code NullArgumentException} with a custom message.
     *
     * @param message the detail message
     * @param cause   the underlying cause, if any
     */
    public NullArgumentException(String message, Throwable cause) {
        super(message, cause);
        this.argumentName = null;
    }
}