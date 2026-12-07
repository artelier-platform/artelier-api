package com.artelier.api.shared.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a required method argument is {@code null}.
 *
 * <p>Represents a <em>caller error</em>: a client or collaborator invoked an
 * operation without providing a mandatory value. Extends {@link ArtelierException}
 * with {@link HttpStatus#BAD_REQUEST} (HTTP 400) so centralized exception
 * handling maps it to a 400 response while exposing {@link #getArgumentName()}
 * for diagnostics.</p>
 *
 * @see ArtelierException
 * @see HttpStatus#BAD_REQUEST
 */
@Getter
public class NullArgumentException extends ArtelierException {

    /**
     * HTTP status code associated with null argument errors.
     */
    private static final HttpStatus STATUS = HttpStatus.BAD_REQUEST;

    /**
     * Name of the argument that was {@code null}.
     */
    private final String argumentName;

    /**
     * Creates a {@code NullArgumentException} for the given argument name.
     *
     * @param argumentName name of the argument that was {@code null}; must not be {@code null}
     * @return a new {@code NullArgumentException} with HTTP 400
     */
    public static NullArgumentException forArgument(String argumentName) {
        return new NullArgumentException(argumentName);
    }

    /**
     * Creates a new {@code NullArgumentException} for the given argument name.
     *
     * @param argumentName name of the {@code null} argument
     */
    private NullArgumentException(String argumentName) {
        super(resolveMessage(argumentName), STATUS);
        this.argumentName = argumentName;
    }

    /**
     * Formats the detail message from the offending argument name.
     *
     * @param argumentName name of the {@code null} argument
     * @return the formatted detail message
     */
    private static String resolveMessage(String argumentName) {
        return argumentName + " must not be null";
    }
}