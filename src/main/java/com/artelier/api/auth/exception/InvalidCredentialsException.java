package com.artelier.api.auth.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when credentials provided during authentication are invalid
 * (for example, an incorrect password).
 *
 * <p>Maps to {@link HttpStatus#UNAUTHORIZED} (HTTP 401), indicating that the
 * request lacks valid authentication credentials for the requested resource.</p>
 *
 * @see ArtelierException
 */
@Getter
public class InvalidCredentialsException extends ArtelierException {

    /**
     * Creates an {@code InvalidCredentialsException} with the default message
     * {@code "Invalid credentials"} and HTTP status {@code 401}.
     *
     * @return a new {@code InvalidCredentialsException} with HTTP 401
     */
    public static InvalidCredentialsException invalid() {
        return new InvalidCredentialsException();
    }

    /**
     * Creates a new {@code InvalidCredentialsException}.
     */
    private InvalidCredentialsException() {
        super("Invalid credentials", HttpStatus.UNAUTHORIZED, null);
    }
}