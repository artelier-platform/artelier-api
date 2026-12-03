package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Excepción lanzada cuando una operación requiere un {@code UserEmail} verificado
 * pero el registro objetivo aún no ha completado la verificación.
 *
 * <p>Se mapea a {@link HttpStatus#CONFLICT} (HTTP 409). La verificación es una
 * transición de estado sobre el recurso; intentar operar sobre un correo no
 * verificado (por ejemplo, promoverlo a primario) entra en conflicto con el
 * estado actual del recurso y no con la sintaxis de la solicitud, por lo que
 * {@code 409} es el semántico correcto (frente a {@code 400} o {@code 403}).</p>
 *
 * <p>El identificador conflictivo se expone vía {@link #getEmailId()} para su
 * manejo programático.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.UserEmail#isVerified()
 */
public class UserEmailNotVerifiedException extends ArtelierException {

    /**
     * El identificador del correo que no está verificado.
     */
    private final UUID emailId;

    /**
     * Crea una nueva {@code UserEmailNotVerifiedException} para el correo
     * especificado.
     *
     * <p>El mensaje generado sigue el patrón
     * {@code "Email with ID <emailId> is not verified"}, preservando el wording
     * usado por la capa de servicio existente.</p>
     *
     * @param emailId el identificador del correo no verificado; no debe ser {@code null}
     */
    public UserEmailNotVerifiedException(UUID emailId) {
        this(emailId, null);
    }

    /**
     * Crea una nueva {@code UserEmailNotVerifiedException} para el correo
     * especificado, encadenando la causa subyacente.
     *
     * @param emailId el identificador del correo no verificado; no debe ser {@code null}
     * @param cause   la causa subyacente; puede ser {@code null}
     */
    public UserEmailNotVerifiedException(UUID emailId, Throwable cause) {
        super(
                "Email with ID " + emailId + " is not verified",
                HttpStatus.CONFLICT,
                cause);
        this.emailId = emailId;
    }

    /**
     * Devuelve el identificador del correo que no está verificado.
     *
     * @return el identificador del correo conflictivo
     */
    public UUID getEmailId() {
        return emailId;
    }
}