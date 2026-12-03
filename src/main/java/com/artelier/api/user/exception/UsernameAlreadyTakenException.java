package com.artelier.api.user.exception;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.http.HttpStatus;

/**
 * Excepción lanzada cuando un intento de registro utiliza un nombre de usuario
 * que ya está tomado por un {@code User} existente.
 *
 * <p>Se mapea a {@link HttpStatus#CONFLICT} (HTTP 409). Los nombres de usuario son
 * globalmente únicos en Artelier y constituyen la credencial principal durante la
 * autenticación, por lo que una colisión es un conflicto de estado con una
 * identidad existente y no una solicitud malformada. Esta excepción es distinta a
 * propósito de {@code UserEmailAlreadyRegisteredException} (que vive en el dominio
 * {@code user}) porque concierne a una invariante de autenticación, no a una
 * invariante del recurso perfil de usuario.</p>
 *
 * <p>La comparación de nombres de usuario se realiza de forma insensible a
 * mayúsculas por el llamador ({@code UserRepository#findByUsernameIgnoreCase}),
 * reflejando que Artelier trata {@code "Alice"} y {@code "alice"} como la misma
 * credencial. El valor crudo suministrado por el cliente se preserva vía
 * {@link #getUsername()} para logging y auditoría; <strong>no</strong> se repite
 * literalmente en el mensaje para mantener el wording orientado al cliente
 * estable y amigable para i18n.</p>
 *
 * @see ArtelierException
 * @see com.artelier.api.user.repository.UserRepository#findByUsernameIgnoreCase(String)
 */
public class UsernameAlreadyTakenException extends ArtelierException {

    /**
     * El nombre de usuario que ya está tomado, tal como lo suministró el cliente.
     */
    private final String username;

    /**
     * Crea una nueva {@code UsernameAlreadyTakenException} para el nombre de
     * usuario especificado.
     *
     * <p>El mensaje generado sigue el patrón {@code "Username is already taken."},
     * preservando el wording ya utilizado por el flujo de registro existente para
     * mantener estables las respuestas de error de la API para los clientes.</p>
     *
     * @param username el nombre de usuario conflictivo; no debe ser {@code null}
     */
    public UsernameAlreadyTakenException(String username) {
        this(username, null);
    }

    /**
     * Crea una nueva {@code UsernameAlreadyTakenException} para el nombre de
     * usuario especificado, encadenando la causa subyacente.
     *
     * @param username el nombre de usuario conflictivo; no debe ser {@code null}
     * @param cause    la causa subyacente; puede ser {@code null}
     */
    public UsernameAlreadyTakenException(String username, Throwable cause) {
        super(
                "Username is already taken.",
                HttpStatus.CONFLICT,
                cause);
        this.username = username;
    }

    /**
     * Devuelve el nombre de usuario que ya está tomado.
     *
     * @return el nombre de usuario conflictivo
     */
    public String getUsername() {
        return username;
    }
}