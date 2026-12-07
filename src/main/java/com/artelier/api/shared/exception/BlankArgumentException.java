package com.artelier.api.shared.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a required string argument is {@code null}, empty,
 * or contains only whitespace.
 *
 * <p>Represents a caller error mapped to {@link HttpStatus#BAD_REQUEST}
 * (HTTP 400) by {@code GlobalExceptionHandler}.</p>
 *
 * @see ArtelierException
 * @see HttpStatus#BAD_REQUEST
 */
@Getter
public class BlankArgumentException extends ArtelierException {

    /**
     * Name of the offending argument that was blank.
     */
    private final String argumentName;

    /**
     * Creates a {@code BlankArgumentException} with a default message for the
     * given argument name.
     *
     * @param argumentName name of the blank argument
     * @return a new {@code BlankArgumentException} with HTTP 400
     */
    public static BlankArgumentException forArgument(String argumentName) {
        return new BlankArgumentException(argumentName);
    }

    private BlankArgumentException(String argumentName) {
        super(argumentName + " must not be blank", HttpStatus.BAD_REQUEST);
        this.argumentName = argumentName;
    }
}