package com.artelier.api.auth.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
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
@Getter
public class InvalidCredentialsException extends ArtelierException {

    /**
     * Crea una {@code InvalidCredentialsException} con el mensaje
     * predeterminado {@code "Invalid credentials"} y estado HTTP {@code 401}.
     *
     * @return una nueva {@code InvalidCredentialsException} con HTTP 401
     */
    public static InvalidCredentialsException invalid() {
        return new InvalidCredentialsException("Invalid credentials", null);
    }

    /**
     * Crea una {@code InvalidCredentialsException} con el mensaje
     * predeterminado {@code "Invalid credentials"} y una causa subyacente.
     *
     * @param cause la causa subyacente; puede ser {@code null}
     * @return una nueva {@code InvalidCredentialsException} con HTTP 401
     */
    public static InvalidCredentialsException invalid(Throwable cause) {
        return new InvalidCredentialsException("Invalid credentials", cause);
    }

    /**
     * Crea una nueva {@code InvalidCredentialsException}.
     *
     * @param message el mensaje descriptivo del error
     * @param cause   la causa subyacente; puede ser {@code null}
     */
    private InvalidCredentialsException(String message, Throwable cause) {
        super(message, HttpStatus.UNAUTHORIZED, cause);
    }
}