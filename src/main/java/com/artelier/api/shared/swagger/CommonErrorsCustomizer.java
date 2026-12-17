package com.artelier.api.shared.swagger;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Adds the error responses that apply to (almost) every endpoint, so controllers
 * only document what is specific to them (409, business rules, etc.).
 *
 * <p>Rules (an existing response is never replaced; if the controller declared the
 * code without a body, only the JSON schema and examples are filled in):
 * <ul>
 *   <li>400 - when the operation receives a body or any parameter.</li>
 *   <li>401 / 403 - only when the operation is secured. Public endpoints
 *       ({@code @SecurityRequirements} with no value) get neither.</li>
 *   <li>404 - when the operation has a path parameter.</li>
 *   <li>500 - always.</li>
 * </ul>
 */
@Component
public class CommonErrorsCustomizer implements OperationCustomizer {

    /** Name given by {@code @Schema(name = "ApiResponse")} on AppResponse. */
    private static final String ENVELOPE_SCHEMA_REF = "#/components/schemas/ApiResponse";
    private static final String JSON = "application/json";

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        ApiResponses responses = operation.getResponses();
        if (responses == null) {
            responses = new ApiResponses();
            operation.setResponses(responses);
        }

        // security == null -> inherits the global bearerAuth; empty list -> public endpoint
        boolean secured = operation.getSecurity() == null || !operation.getSecurity().isEmpty();
        List<Parameter> params = operation.getParameters() == null ? List.of() : operation.getParameters();
        boolean hasInput = operation.getRequestBody() != null || !params.isEmpty();
        boolean hasPathParam = params.stream().anyMatch(p -> "path".equals(p.getIn()));

        if (hasInput) {
            ensure(responses, "400",
                    "Invalid request: validation failed, malformed body or invalid parameter",
                    List.of(
                            Map.entry("validation-failed", SwaggerExamples.VALIDATION_FAILED),
                            Map.entry("invalid-parameter", SwaggerExamples.INVALID_UUID)));
        }
        if (secured) {
            ensure(responses, "401",
                    "Authentication required: the Bearer token is missing, expired or invalid",
                    List.of(Map.entry("unauthorized", SwaggerExamples.UNAUTHORIZED)));
            ensure(responses, "403",
                    "The authenticated user is not allowed to perform this operation",
                    List.of(Map.entry("forbidden", SwaggerExamples.FORBIDDEN)));
        }
        if (hasPathParam) {
            ensure(responses, "404",
                    "The requested resource does not exist",
                    List.of(Map.entry("not-found", SwaggerExamples.NOT_FOUND)));
        }
        ensure(responses, "500",
                "Unexpected server error",
                List.of(Map.entry("server-error", SwaggerExamples.SERVER_ERROR)));

        sortByStatus(responses);
        return operation;
    }

    private static void ensure(ApiResponses responses, String code, String defaultDescription,
                               List<Map.Entry<String, String>> examples) {
        ApiResponse response = responses.get(code);
        if (response == null) {
            response = new ApiResponse();
            responses.addApiResponse(code, response);
        }
        if (response.getDescription() == null || response.getDescription().isBlank()) {
            response.setDescription(defaultDescription);
        }
        if (response.getContent() == null || response.getContent().isEmpty()) {
            response.setContent(jsonContent(examples));
        }
    }

    private static Content jsonContent(List<Map.Entry<String, String>> examples) {
        MediaType mediaType = new MediaType().schema(new Schema<>().$ref(ENVELOPE_SCHEMA_REF));
        examples.forEach(e -> mediaType.addExamples(e.getKey(), example(e.getValue())));
        return new Content().addMediaType(JSON, mediaType);
    }

    /** Parsed as JSON so Swagger UI renders an object, not an escaped string. */
    private static Example example(String json) {
        try {
            return new Example().value(Json.mapper().readTree(json));
        } catch (IOException e) {
            throw new UncheckedIOException("Invalid JSON in SwaggerExamples", e);
        }
    }

    /** Keeps 200, 201, 400, 401... in order even though some codes were added late. */
    private static void sortByStatus(ApiResponses responses) {
        Map<String, ApiResponse> sorted = new TreeMap<>(responses);
        responses.clear();
        responses.putAll(sorted);
    }
}