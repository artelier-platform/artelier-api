package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

/**
 * Excepción lanzada cuando una operación violaría una invariante de negocio que
 * gobierna la colección de correos electrónicos de un {@code User}.
 *
 * <p>Se mapea a {@link HttpStatus#CONFLICT} (HTTP 409). Las invariantes que
 * Artelier impone son:</p>
 * <ul>
 *   <li>{@link Reason#MAX_EMAILS_REACHED} — un usuario puede poseer como máximo
 *       {@code MAX_EMAILS_PER_USER} direcciones.</li>
 *   <li>{@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE} — la dirección primaria no puede
 *       eliminarse; primero debe degradarse promoviendo otra dirección verificada.</li>
 *   <li>{@link Reason#LAST_EMAIL_NOT_REMOVABLE} — un usuario debe conservar al
 *       menos una dirección en todo momento.</li>
 * </ul>
 *
 * <p>Agrupar estas reglas bajo una sola excepción mantiene la capa de servicio
 * expresiva (un {@code throw} por regla) y permite que
 * {@code GlobalExceptionHandler} discrimine por {@link #getReason()} al generar
 * códigos de error o claves i18n. El texto del mensaje replica el wording ya
 * utilizado por el servicio para mantener estables las respuestas de la API.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.service.impl.UserEmailServiceImpl
 */
public class EmailCollectionPolicyViolationException extends ArtelierException {

    /**
     * Enumera la invariante de negocio específica que fue violada.
     */
    public enum Reason {

        /**
         * El usuario ya posee el número máximo de direcciones de correo permitido.
         */
        MAX_EMAILS_REACHED,

        /**
         * La dirección objetivo de la eliminación es la dirección primaria del usuario.
         */
        PRIMARY_EMAIL_NOT_REMOVABLE,

        /**
         * La dirección objetivo de la eliminación es la última dirección restante del usuario.
         */
        LAST_EMAIL_NOT_REMOVABLE
    }

    /**
     * La invariante específica que fue violada.
     */
    private final Reason reason;

    /**
     * Identificador del usuario cuya colección de correos se vio afectada.
     */
    private final UUID userId;

    /**
     * Identificador del correo involucrado en la violación, cuando aplica.
     * Es {@code null} para {@link Reason#MAX_EMAILS_REACHED}, que no está atada a
     * una dirección existente específica.
     */
    private final UUID emailId;

    /**
     * Crea una nueva violación para la invariante {@link Reason#MAX_EMAILS_REACHED}.
     *
     * @param userId el usuario que alcanzó el tope; no debe ser {@code null}
     */
    public EmailCollectionPolicyViolationException(UUID userId) {
        this(userId, null);
    }

    /**
     * Crea una nueva violación para la invariante {@link Reason#MAX_EMAILS_REACHED},
     * encadenando la causa subyacente.
     *
     * @param userId el usuario que alcanzó el tope; no debe ser {@code null}
     * @param cause  la causa subyacente; puede ser {@code null}
     */
    public EmailCollectionPolicyViolationException(UUID userId, Throwable cause) {
        super(
                "User with ID " + userId + " has reached the maximum number of emails",
                HttpStatus.CONFLICT,
                cause);
        this.reason = Reason.MAX_EMAILS_REACHED;
        this.userId = userId;
        this.emailId = null;
    }

    /**
     * Crea una nueva violación para la invariante e identificadores especificados.
     *
     * <p>Plantillas de mensaje por razón:</p>
     * <ul>
     *   <li>{@link Reason#PRIMARY_EMAIL_NOT_REMOVABLE} —
     *       {@code "Cannot remove primary email with ID <emailId>"}</li>
     *   <li>{@link Reason#LAST_EMAIL_NOT_REMOVABLE} —
     *       {@code "User with ID <userId> must have at least one email"}</li>
     * </ul>
     *
     * @param reason  la invariante violada; no debe ser {@code null}
     * @param userId  el usuario afectado; no debe ser {@code null}
     * @param emailId el correo afectado; puede ser {@code null} cuando no aplica
     */
    public EmailCollectionPolicyViolationException(Reason reason, UUID userId, UUID emailId) {
        this(reason, userId, emailId, null);
    }

    /**
     * Crea una nueva violación para la invariante e identificadores especificados,
     * encadenando la causa subyacente.
     *
     * @param reason  la invariante violada; no debe ser {@code null}
     * @param userId  el usuario afectado; no debe ser {@code null}
     * @param emailId el correo afectado; puede ser {@code null} cuando no aplica
     * @param cause   la causa subyacente; puede ser {@code null}
     */
    public EmailCollectionPolicyViolationException(Reason reason, UUID userId, UUID emailId, Throwable cause) {
        super(buildMessage(reason, userId, emailId), HttpStatus.CONFLICT, cause);
        this.reason = reason;
        this.userId = userId;
        this.emailId = emailId;
    }

    /**
     * Construye el mensaje detallado para una violación de invariante dada.
     *
     * @param reason  la invariante violada
     * @param userId  el usuario afectado
     * @param emailId el correo afectado, posiblemente {@code null}
     * @return el mensaje detallado formateado
     */
    private static String buildMessage(Reason reason, UUID userId, UUID emailId) {
        return switch (reason) {
            case PRIMARY_EMAIL_NOT_REMOVABLE ->
                    "Cannot remove primary email with ID " + emailId;
            case LAST_EMAIL_NOT_REMOVABLE ->
                    "User with ID " + userId + " must have at least one email";
            case MAX_EMAILS_REACHED ->
                    "User with ID " + userId + " has reached the maximum number of emails";
        };
    }

    /**
     * Devuelve la invariante específica que fue violada.
     *
     * @return la razón violada
     */
    public Reason getReason() {
        return reason;
    }

    /**
     * Devuelve el identificador del usuario cuya colección de correos se vio afectada.
     *
     * @return el identificador del usuario afectado
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Devuelve el identificador del correo involucrado en la violación, si aplica.
     *
     * @return el identificador del correo afectado, o {@code null}
     */
    public UUID getEmailId() {
        return emailId;
    }
}