package com.artelier.api.auth.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Excepción lanzada cuando se supera el número máximo de intentos permitidos
 * por el mecanismo de rate limiting (por ejemplo, al iniciar sesión).
 *
 * <p>Se mapea a {@link HttpStatus#TOO_MANY_REQUESTS} (HTTP 429), indicando que
 * el cliente ha excedido la cuota de intentos permitidos y debe esperar antes
 * de volver a intentarlo.</p>
 *
 * @see ArtelierException
 */
public class RateLimitExceededException extends ArtelierException {

    /**
     * Crea una nueva {@code RateLimitExceededException} con el mensaje
     * predeterminado y estado HTTP {@code 429}.
     */
    public RateLimitExceededException() {
        super("Rate limit exceeded. Too many attempts, please try again later.", HttpStatus.TOO_MANY_REQUESTS);
    }

    /**
     * Crea una nueva {@code RateLimitExceededException} con un mensaje
     * personalizado y estado HTTP {@code 429}.
     *
     * @param message detalle del límite de intentos excedido
     */
    public RateLimitExceededException(String message) {
        super(message, HttpStatus.TOO_MANY_REQUESTS);
    }
}