package com.artelier.api.integration.wompi.config;

import com.artelier.api.integration.wompi.exception.WompiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Response;
import feign.codec.ErrorDecoder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.InputStream;

/**
 * Feign {@link ErrorDecoder} that translates non-2xx responses from the Wompi
 * API into {@link WompiException} instances.
 *
 * <p>The Wompi error body has the shape {@code { "error": { "type": "...",
 * "reason": "...", "messages": {...} } }}. This decoder extracts the
 * {@code type} as the machine-readable code and the {@code reason} (falling
 * back to the raw {@code messages} node) as the human-readable message.</p>
 *
 * <p>Status mapping:</p>
 * <ul>
 *   <li>{@code 401} → {@code INVALID_KEY}, surfaced to callers as {@code 500}
 *       (the API key misconfiguration is a server-side issue, not a client
 *       authentication problem).</li>
 *   <li>{@code 422} → passthrough of the Wompi code and reason.</li>
 *   <li>{@code 404} → {@code NOT_FOUND}.</li>
 *   <li>Any other non-2xx → passthrough of the Wompi code and reason.</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class WompiErrorDecoder implements ErrorDecoder {

    private static final String DEFAULT_CODE = "UNKNOWN";
    private static final String DEFAULT_MESSAGE = "Wompi communication error";

    private final ObjectMapper objectMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    public Exception decode(String methodKey, Response response) {
        WompiError error = parseError(methodKey, response);
        HttpStatus status = resolveStatus(response.status());

        log.error("Wompi error [{}] {}: {} - {}",
                response.status(), methodKey, error.code(), error.message());

        return switch (response.status()) {
            case 401 -> WompiException.of(
                    "INVALID_KEY",
                    "Wompi authentication failed. Check your API keys.",
                    HttpStatus.INTERNAL_SERVER_ERROR);
            case 422 -> WompiException.of(error.code(), error.message(), HttpStatus.UNPROCESSABLE_CONTENT);
            case 404 -> WompiException.of(
                    "NOT_FOUND",
                    "Wompi resource not found.",
                    HttpStatus.NOT_FOUND);
            default -> WompiException.of(error.code(), error.message(), status);
        };
    }

    /**
     * Parses the Wompi error body into a code/message pair, tolerating a
     * missing or malformed body.
     */
    private WompiError parseError(String methodKey, Response response) {
        if (response.body() == null) {
            return new WompiError(DEFAULT_CODE, DEFAULT_MESSAGE);
        }
        try (InputStream body = response.body().asInputStream()) {
            JsonNode root = objectMapper.readTree(body);
            JsonNode error = root.path("error");
            if (error.isMissingNode()) {
                return new WompiError(DEFAULT_CODE, DEFAULT_MESSAGE);
            }
            String code = error.path("type").asText(DEFAULT_CODE);
            String message = error.path("reason").asText(error.path("messages").toString());
            return new WompiError(code, message);
        } catch (IOException e) {
            log.warn("Could not parse Wompi error body for method {}", methodKey);
            return new WompiError(DEFAULT_CODE, DEFAULT_MESSAGE);
        }
    }

    /**
     * Resolves an HTTP status from the raw status code, falling back to
     * {@code 500} when the status is unknown.
     */
    private HttpStatus resolveStatus(int rawStatus) {
        HttpStatus status = HttpStatus.resolve(rawStatus);
        return status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
    }

    /**
     * Internal value object holding the parsed Wompi error code and message.
     */
    private record WompiError(String code, String message) {
    }
}