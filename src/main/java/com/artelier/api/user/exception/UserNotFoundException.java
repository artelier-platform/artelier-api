package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Excepción lanzada cuando un {@code User} identificado por su clave primaria no
 * puede resolverse dentro de la aplicación Artelier.
 *
 * <p>Se mapea a {@link HttpStatus#NOT_FOUND} (HTTP 404). Esta excepción se lanza
 * en operaciones orientadas al usuario que requieren un agregado {@code User}
 * existente como precondición (p. ej. añadir un correo, promover un correo
 * primario o eliminar uno secundario) y el {@code userId} suministrado no
 * corresponde a ningún registro persistido. Es distinta a propósito de
 * {@link UserEmailNotFoundException} para mantener explícito el recurso
 * conflictivo en las respuestas de error de la API y en los logs.</p>
 *
 * <p>El identificador conflictivo se expone vía {@link #getUserId()} para su
 * manejo programático en {@code GlobalExceptionHandler}, tests o logging de
 * auditoría.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.User
 */
public class UserNotFoundException extends ArtelierException {

    /**
     * El identificador del usuario que no pudo resolverse.
     */
    private final UUID userId;

    /**
     * Crea una nueva {@code UserNotFoundException} para el identificador de usuario
     * especificado.
     *
     * <p>El mensaje generado sigue el patrón
     * {@code "User with ID <userId> not found"}, preservando el wording ya usado
     * por la capa de servicio existente para mantener estables las respuestas de
     * error para los clientes.</p>
     *
     * @param userId el identificador del usuario ausente; no debe ser {@code null}
     */
    public UserNotFoundException(UUID userId) {
        this(userId, null);
    }

    /**
     * Crea una nueva {@code UserNotFoundException} para el identificador de usuario
     * especificado, encadenando la causa subyacente.
     *
     * @param userId el identificador del usuario ausente; no debe ser {@code null}
     * @param cause  la causa subyacente; puede ser {@code null}
     */
    public UserNotFoundException(UUID userId, Throwable cause) {
        super(
                "User with ID " + userId + " not found",
                HttpStatus.NOT_FOUND,
                cause);
        this.userId = userId;
    }

    /**
     * Devuelve el identificador del usuario que no pudo resolverse.
     *
     * @return el identificador del usuario conflictivo
     */
    public UUID getUserId() {
        return userId;
    }
}