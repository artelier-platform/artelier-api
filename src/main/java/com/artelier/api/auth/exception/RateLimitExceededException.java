package com.artelier.api.auth.exception;

import com.artelier.api.shared.exception.ArtelierException;
import lombok.Getter;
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
@Getter
public class RateLimitExceededException extends ArtelierException {

    private static final String DEFAULT_MESSAGE = "Rate limit exceeded. Too many attempts, please try again later.";

    /**
     * Crea una {@code RateLimitExceededException} con el mensaje
     * predeterminado y estado HTTP {@code 429}.
     *
     * @return una nueva {@code RateLimitExceededException} con HTTP 429
     */
    public static RateLimitExceededException exceeded() {
        return new RateLimitExceededException(DEFAULT_MESSAGE, null);
    }

    /**
     * Crea una {@code RateLimitExceededException} con el mensaje
     * predeterminado, estado HTTP {@code 429} y una causa subyacente.
     *
     * @param cause la causa subyacente; puede ser {@code null}
     * @return una nueva {@code RateLimitExceededException} con HTTP 429
     */
    public static RateLimitExceededException exceeded(Throwable cause) {
        return new RateLimitExceededException(DEFAULT_MESSAGE, cause);
    }

    /**
     * Crea una {@code RateLimitExceededException} con un mensaje
     * personalizado y estado HTTP {@code 429}.
     *
     * @param message detalle del límite de intentos excedido
     * @return una nueva {@code RateLimitExceededException} con HTTP 429
     */
    public static RateLimitExceededException of(String message) {
        return new RateLimitExceededException(message, null);
    }

    /**
     * Crea una {@code RateLimitExceededException} con un mensaje
     * personalizado, estado HTTP {@code 429} y una causa subyacente.
     *
     * @param message detalle del límite de intentos excedido
     * @param cause   la causa subyacente; puede ser {@code null}
     * @return una nueva {@code RateLimitExceededException} con HTTP 429
     */
    public static RateLimitExceededException of(String message, Throwable cause) {
        return new RateLimitExceededException(message, cause);
    }

    /**
     * Crea una nueva {@code RateLimitExceededException}.
     *
     * @param message detalle del límite de intentos excedido
     * @param cause   la causa subyacente; puede ser {@code null}
     */
    private RateLimitExceededException(String message, Throwable cause) {
        super(message, HttpStatus.TOO_MANY_REQUESTS, cause);
    }
}