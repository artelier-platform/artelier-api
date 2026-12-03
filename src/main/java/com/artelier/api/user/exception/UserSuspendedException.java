package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Excepción lanzada cuando se intenta una operación mutadora de estado sobre un
 * {@code User} cuyo estado es {@code SUSPENDED}.
 *
 * <p>Se mapea a {@link HttpStatus#FORBIDDEN} (HTTP 403). La suspensión es una
 * acción administrativa deliberada que congela la cuenta; cualquier intento por
 * parte del propietario (o de cualquier llamador actuando en su nombre) de mutar
 * el estado de sus correos debe rechazarse aunque la identidad esté autenticada.
 * Esta excepción hace explícita esa intención y la distingue de un error de
 * permisos genérico.</p>
 *
 * <p>El identificador conflictivo se expone vía {@link #getUserId()} para su
 * manejo programático.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.enums.UserStatus#SUSPENDED
 */
public class UserSuspendedException extends ArtelierException {

    /**
     * El identificador del usuario suspendido.
     */
    private final UUID userId;

    /**
     * Crea una nueva {@code UserSuspendedException} para el usuario suspendido
     * especificado.
     *
     * <p>El mensaje generado sigue el patrón
     * {@code "User with ID <userId> is suspended"}, preservando el wording ya usado
     * por la capa de servicio existente.</p>
     *
     * @param userId el identificador del usuario suspendido; no debe ser {@code null}
     */
    public UserSuspendedException(UUID userId) {
        this(userId, null);
    }

    /**
     * Crea una nueva {@code UserSuspendedException} para el usuario suspendido
     * especificado, encadenando la causa subyacente.
     *
     * @param userId el identificador del usuario suspendido; no debe ser {@code null}
     * @param cause  la causa subyacente; puede ser {@code null}
     */
    public UserSuspendedException(UUID userId, Throwable cause) {
        super(
                "User with ID " + userId + " is suspended",
                HttpStatus.FORBIDDEN,
                cause);
        this.userId = userId;
    }

    /**
     * Devuelve el identificador del usuario suspendido.
     *
     * @return el identificador del usuario conflictivo
     */
    public UUID getUserId() {
        return userId;
    }
}