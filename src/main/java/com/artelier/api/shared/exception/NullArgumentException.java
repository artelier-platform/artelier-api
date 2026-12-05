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
@Getter
public class NullArgumentException extends IllegalArgumentException {

    /**
     * The HTTP status associated with this exception (always {@link HttpStatus#BAD_REQUEST}).
     */
    private final HttpStatus status = HttpStatus.BAD_REQUEST;

    /**
     * The name of the argument that was {@code null}.
     */
    private final String argumentName;

    /**
     * Creates a {@code NullArgumentException} for the given argument name.
     *
     * @param argumentName the name of the argument that was {@code null}; must not be {@code null}
     * @return a new {@code NullArgumentException} with HTTP 400
     */
    public static NullArgumentException forArgument(String argumentName) {
        return new NullArgumentException(argumentName, null, null);
    }

    /**
     * Creates a {@code NullArgumentException} with a custom detail message.
     *
     * @param message the detail message explaining the null argument violation
     * @return a new {@code NullArgumentException} with HTTP 400
     */
    public static NullArgumentException withMessage(String message) {
        return new NullArgumentException(null, message, null);
    }

    /**
     * Creates a {@code NullArgumentException} with a custom detail message and
     * an underlying cause.
     *
     * @param message the detail message explaining the null argument violation
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code NullArgumentException} with HTTP 400
     */
    public static NullArgumentException withMessage(String message, Throwable cause) {
        return new NullArgumentException(null, message, cause);
    }

    /**
     * Creates a new {@code NullArgumentException} either from an argument name
     * or from an explicit detail message and optional cause.
     *
     * @param argumentName the name of the null argument, or {@code null} when using a custom message
     * @param message      the explicit detail message, or {@code null} to format from {@code argumentName}
     * @param cause        the underlying cause; may be {@code null}
     */
    private NullArgumentException(String argumentName, String message, Throwable cause) {
        super(resolveMessage(argumentName, message), cause);
        this.argumentName = argumentName;
    }

    /**
     * Resolves the exception detail message from an explicit message or from
     * the offending argument name.
     *
     * @param argumentName the name of the null argument, if available
     * @param message      the explicit detail message, if available
     * @return the formatted detail message
     */
    private static String resolveMessage(String argumentName, String message) {
        if (message != null) {
            return message;
        }
        return argumentName + " must not be null";
    }
}