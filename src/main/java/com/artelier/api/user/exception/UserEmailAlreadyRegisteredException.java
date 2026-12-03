package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Excepción lanzada al intentar registrar una dirección de correo que ya existe
 * en el sistema, independientemente de qué usuario sea su propietario.
 *
 * <p>Se mapea a {@link HttpStatus#CONFLICT} (HTTP 409). Las direcciones de correo
 * son globalmente únicas en Artelier (ver la restricción única de
 * {@code users_emails}), por lo que un duplicado es un conflicto de estado y no
 * un error de validación. Esta excepción se lanza tanto desde la comprobación
 * previa a la inserción como desde el fallback de
 * {@code DataIntegrityViolationException} que protege contra condiciones de
 * carrera entre registros concurrentes.</p>
 *
 * <p>La dirección conflictiva se expone vía {@link #getEmail()} para su manejo
 * programático.</p>
 *
 * @see ArtelierException
 * @see org.springframework.dao.DataIntegrityViolationException
 */
public class UserEmailAlreadyRegisteredException extends ArtelierException {

    /**
     * La dirección de correo que ya está registrada.
     */
    private final String email;

    /**
     * Crea una nueva {@code UserEmailAlreadyRegisteredException} para la dirección
     * especificada.
     *
     * <p>El mensaje generado sigue el patrón
     * {@code "Email <email> is already registered"}, preservando el wording usado
     * por la capa de servicio existente.</p>
     *
     * @param email la dirección duplicada; no debe ser {@code null}
     */
    public UserEmailAlreadyRegisteredException(String email) {
        this(email, null);
    }

    /**
     * Crea una nueva {@code UserEmailAlreadyRegisteredException} para la dirección
     * especificada, encadenando la causa subyacente.
     *
     * @param email la dirección duplicada; no debe ser {@code null}
     * @param cause la causa subyacente; puede ser {@code null}
     */
    public UserEmailAlreadyRegisteredException(String email, Throwable cause) {
        super(
                "Email " + email + " is already registered",
                HttpStatus.CONFLICT,
                cause);
        this.email = email;
    }

    /**
     * Devuelve la dirección de correo que ya está registrada.
     *
     * @return la dirección duplicada
     */
    public String getEmail() {
        return email;
    }
}