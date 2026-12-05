package com.artelier.api.shared.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

/**
 * Standard envelope that wraps every JSON response of the API.
 *
 * <p>Every endpoint returns an instance of this wrapper, so clients can rely on a
 * uniform shape regardless of the operation: a {@code boolean} {@code success}
 * flag, a human-readable {@code message}, and an optional {@code data} payload.
 * This is the single contract the frontend and any other consumer can code
 * against; errors are not represented by a different shape, only by
 * {@code success = false}.</p>
 *
 * <h2>Serialization</h2>
 * <p>The class is annotated with {@link JsonInclude.Include#NON_NULL} at the
 * class level: fields whose value is {@code null} are omitted from the JSON
 * output. Concretely:</p>
 * <ul>
 *   <li>On success with data, the JSON contains {@code success},
 *       {@code message}, and {@code data}.</li>
 *   <li>On success without data (e.g. a 204-style acknowledgement expressed as
 *       {@code 200} with no payload), the JSON omits {@code data} entirely
 *       instead of emitting {@code "data": null}.</li>
 *   <li>On error, the JSON contains {@code success} and {@code message}; the
 *       {@code data} field is omitted.</li>
 * </ul>
 * <p>This keeps responses compact and avoids the ambiguity of a literal
 * {@code null} in the payload.</p>
 *
 * <h2>Construction</h2>
 * <p>Instances are created through the static factories
 * ({@link #success(String, Object)}, {@link #success(String)},
 * {@link #error(String)}). The {@link AllArgsConstructor} is kept for Jackson
 * deserialization in tests and for reflective tooling; application code should
 * not invoke the constructor directly.</p>
 *
 * @param <T> type of the response payload
 * @see #success(String, Object)
 * @see #success(String)
 * @see #error(String)
 */
@Getter
@Setter
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(
        name = "ApiResponse",
        description = "Standard API response wrapper used for all endpoints"
)
public class AppResponse<T> {

    /**
     * Indicates whether the request was successful.
     *
     * <p>{@code true} for {@code 2xx} outcomes, {@code false} for every error
     * response produced by the global exception handler. Clients should branch on
     * this flag rather than on the HTTP status alone, because some error
     * conditions are surfaced with the same status as success in legacy
     * endpoints (the flag disambiguates).</p>
     */
    @Schema(
            description = "Indicates whether the request was successful",
            example = "true",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    private boolean success;

    /**
     * Human-readable message describing the result.
     *
     * <p>Intended for end users and for logging, <strong>not</strong> for
     * programmatic branching: it is a presentation string and may change between
     * releases. Clients that need to react to specific errors should rely on the
     * HTTP status code and, where applicable, on a structured error code (this
     * envelope does not currently carry one).</p>
     *
     * <p>The message never contains sensitive data (no tokens, no credentials, no
     * internal stack traces).</p>
     */
    @Schema(
            description = "Human-readable message describing the result",
            example = "Product created successfully",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    private String message;

    /**
     * Response payload containing the requested data.
     *
     * <p>Its type depends on the endpoint (a {@code UserProfileResponse}, a
     * {@code Page<...>}, a {@code StatsResponse}, etc.). It is {@code null} —
     * and therefore omitted from the JSON thanks to
     * {@link JsonInclude.Include#NON_NULL} — when the operation has no payload
     * to return (success without data, or any error).</p>
     *
     * <p>When present, the payload is expected to be fully materialized (no lazy
     * JPA proxies leak into it), since it is serialized outside the persistence
     * context.</p>
     */
    @Schema(
            description = "Response payload containing requested data",
            nullable = true
    )
    private T data;

    /**
     * Creates a successful response with a payload.
     *
     * @param message the human-readable success message; must not be {@code null}
     * @param data    the response payload; may be {@code null}, in which case it
     *                is omitted from the JSON
     * @param <T>     the payload type
     * @return a new success envelope; never {@code null}
     */
    public static <T> AppResponse<T> success(String message, T data) {
        return new AppResponse<>(true, message, data);
    }

    /**
     * Creates a successful response without a payload.
     *
     * <p>Use for operations that succeed but have nothing to return (e.g. an
     * acknowledgement). The resulting JSON omits the {@code data} field entirely
     * thanks to {@link JsonInclude.Include#NON_NULL}.</p>
     *
     * @param message the human-readable success message; must not be {@code null}
     * @param <T>     the payload type (inferred from context; the envelope carries
     *                no data)
     * @return a new success envelope; never {@code null}
     */
    public static <T> AppResponse<T> success(String message) {
        return new AppResponse<>(true, message, null);
    }

    /**
     * Creates an error response.
     *
     * <p>Error responses never carry a payload: the {@code data} field is
     * {@code null} and is omitted from the JSON. The {@code message} is the
     * human-readable description produced by the global exception handler; it
     * never contains stack traces, credentials, or tokens.</p>
     *
     * @param message the human-readable error message; must not be {@code null}
     * @param <T>     the payload type (unused; present so the return type composes
     *                with the controller signature)
     * @return a new error envelope; never {@code null}
     */
    public static <T> AppResponse<T> error(String message) {
        return new AppResponse<>(false, message, null);
    }
}