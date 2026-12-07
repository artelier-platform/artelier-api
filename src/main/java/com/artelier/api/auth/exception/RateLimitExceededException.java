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
        return new RateLimitExceededException();
    }
    /**
     * Crea una nueva {@code RateLimitExceededException}.
     */
    private RateLimitExceededException() {
        super(RateLimitExceededException.DEFAULT_MESSAGE, HttpStatus.TOO_MANY_REQUESTS, null);
    }
}