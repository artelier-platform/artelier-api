package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Excepción lanzada cuando un registro {@code UserEmail} no puede resolverse, ya
 * sea por su dirección (durante la resolución de destinatarios) o por su clave
 * primaria acotada a un propietario específico.
 *
 * <p>Se mapea a {@link HttpStatus#NOT_FOUND} (HTTP 404). Se ofrecen dos
 * estrategias de construcción:</p>
 * <ul>
 *   <li><b>Por dirección</b> — para flujos que resuelven un nombre de usuario o
 *       propietario a partir de una dirección de correo sin procesar
 *       ({@link #UserEmailNotFoundException(String)}).</li>
 *   <li><b>Por identificador acotado al propietario</b> — para flujos que operan
 *       sobre un recurso de correo específico propiedad de un usuario dado, donde
 *       se conocen tanto el identificador del correo como el del usuario
 *       propietario ({@link #UserEmailNotFoundException(UUID, UUID)}). Esto evita
 *       filtrar si un correo existe o no cuando pertenece a otro usuario.</li>
 * </ul>
 *
 * <p>Los identificadores conflictivos se exponen vía {@link #getEmail()},
 * {@link #getEmailId()} y {@link #getUserId()} para su manejo programático.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.entity.UserEmail
 */
public class UserEmailNotFoundException extends ArtelierException {

    /**
     * La dirección de correo que no pudo resolverse, cuando la búsqueda fue por dirección.
     * Es {@code null} cuando la búsqueda fue por identificador.
     */
    private final String email;

    /**
     * El identificador del correo que no pudo resolverse, cuando la búsqueda fue por ID.
     * Es {@code null} cuando la búsqueda fue por dirección.
     */
    private final UUID emailId;

    /**
     * El identificador del usuario propietario, cuando la búsqueda estuvo acotada a un
     * propietario. Es {@code null} cuando la búsqueda fue por dirección.
     */
    private final UUID userId;

    /**
     * Crea una nueva {@code UserEmailNotFoundException} para una dirección de correo
     * no resuelta.
     *
     * <p>El mensaje generado sigue el patrón {@code "Email no encontrado: <email>"},
     * preservando el wording usado por el flujo de resolución de destinatarios.</p>
     *
     * @param email la dirección de correo que no se encontró; no debe ser {@code null}
     */
    public UserEmailNotFoundException(String email) {
        this(email, null);
    }

    /**
     * Crea una nueva {@code UserEmailNotFoundException} para una dirección de correo
     * no resuelta, encadenando la causa subyacente.
     *
     * @param email la dirección de correo que no se encontró; no debe ser {@code null}
     * @param cause la causa subyacente; puede ser {@code null}
     */
    public UserEmailNotFoundException(String email, Throwable cause) {
        super(
                "Email no encontrado: " + email,
                HttpStatus.NOT_FOUND,
                cause);
        this.email = email;
        this.emailId = null;
        this.userId = null;
    }

    /**
     * Crea una nueva {@code UserEmailNotFoundException} para un identificador de
     * correo que no existe o que no pertenece al usuario especificado.
     *
     * <p>El mensaje generado sigue el patrón
     * {@code "Email with ID <emailId> not found for user with ID <userId>"},
     * preservando el wording usado por la capa de servicio existente.</p>
     *
     * @param emailId el identificador del correo ausente; no debe ser {@code null}
     * @param userId  el identificador del propietario esperado; no debe ser {@code null}
     */
    public UserEmailNotFoundException(UUID emailId, UUID userId) {
        this(emailId, userId, null);
    }

    /**
     * Crea una nueva {@code UserEmailNotFoundException} para un identificador de
     * correo que no existe o que no pertenece al usuario especificado, encadenando
     * la causa subyacente.
     *
     * @param emailId el identificador del correo ausente; no debe ser {@code null}
     * @param userId  el identificador del propietario esperado; no debe ser {@code null}
     * @param cause   la causa subyacente; puede ser {@code null}
     */
    public UserEmailNotFoundException(UUID emailId, UUID userId, Throwable cause) {
        super(
                "Email with ID " + emailId + " not found for user with ID " + userId,
                HttpStatus.NOT_FOUND,
                cause);
        this.email = null;
        this.emailId = emailId;
        this.userId = userId;
    }

    /**
     * Crea una nueva {@code UserEmailNotFoundException} para un identificador de
     * correo no resuelto, sin acotar a un propietario.
     *
     * <p>Se usa en flujos que resuelven un correo directamente por ID (p. ej.
     * verificación basada en token) donde el propietario no es una precondición.
     * El mensaje generado sigue el patrón
     * {@code "Email with ID <emailId> not found"}.</p>
     *
     * @param emailId el identificador del correo ausente; no debe ser {@code null}
     */
    public UserEmailNotFoundException(UUID emailId) {
        this(emailId, (Throwable) null);
    }

    /**
     * Crea una nueva {@code UserEmailNotFoundException} para un identificador de
     * correo no resuelto, sin acotar a un propietario, encadenando la causa
     * subyacente.
     *
     * @param emailId el identificador del correo ausente; no debe ser {@code null}
     * @param cause   la causa subyacente; puede ser {@code null}
     */
    public UserEmailNotFoundException(UUID emailId, Throwable cause) {
        super(
                "Email with ID " + emailId + " not found",
                HttpStatus.NOT_FOUND,
                cause);
        this.email = null;
        this.emailId = emailId;
        this.userId = null;
    }

    /**
     * Devuelve la dirección de correo que no pudo resolverse, si la búsqueda fue por
     * dirección.
     *
     * @return la dirección conflictiva, o {@code null} para búsquedas por identificador
     */
    public String getEmail() {
        return email;
    }

    /**
     * Devuelve el identificador del correo que no pudo resolverse, si la búsqueda fue
     * por ID.
     *
     * @return el identificador conflictivo, o {@code null} para búsquedas por dirección
     */
    public UUID getEmailId() {
        return emailId;
    }

    /**
     * Devuelve el identificador del usuario propietario, si la búsqueda estuvo
     * acotada a un propietario.
     *
     * @return el identificador del propietario esperado, o {@code null} cuando no
     *         estuvo acotada
     */
    public UUID getUserId() {
        return userId;
    }
}