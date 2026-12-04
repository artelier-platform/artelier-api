package com.artelier.api.auth.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Excepción lanzada cuando las credenciales proporcionadas durante la
 * autenticación son inválidas (por ejemplo, una contraseña incorrecta).
 *
 * <p>Se mapea a {@link HttpStatus#UNAUTHORIZED} (HTTP 401), indicando que la
 * solicitud carece de credenciales de autenticación válidas para el recurso
 * solicitado.</p>
 *
 * @see ArtelierException
 */
public class InvalidCredentialsException extends ArtelierException {

    /**
     * Crea una nueva {@code InvalidCredentialsException} con el mensaje
     * predeterminado {@code "Invalid credentials"} y estado HTTP {@code 401}.
     */
    public InvalidCredentialsException() {
        super("Invalid credentials", HttpStatus.UNAUTHORIZED);
    }
}