package com.artelier.api.shared.exception;

import com.artelier.api.integration.wompi.exception.WompiException;
import com.artelier.api.shared.dto.AppResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.util.StringUtils;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Map;

/**
 * Centralized REST exception handler that translates application, framework, and integration errors
 * into consistent {@link AppResponse} envelopes.
 */
@Slf4j
@RestControllerAdvice
@SuppressWarnings("unused")
public class GlobalExceptionHandler {

    // ---------------------------------------------------------------------
    // Artelier domain exceptions
    // ---------------------------------------------------------------------

    /**
     * Handles base domain exceptions using their declared HTTP status and message.
     *
     * @param ex domain exception raised by the application
     * @return error response matching the exception's status
     */
    @ExceptionHandler(ArtelierException.class)
    public ResponseEntity<AppResponse<Void>> handleArtelierException(ArtelierException ex) {
        return ResponseEntity.status(ex.getStatus()).body(AppResponse.error(ex.getMessage()));
    }

    /**
     * Handles blank-argument domain exceptions and includes the offending argument name when present.
     *
     * @param ex exception indicating a blank required argument
     * @return error response containing argument metadata if available
     */
    @ExceptionHandler(BlankArgumentException.class)
    public ResponseEntity<AppResponse<Object>> handleBlankArgument(BlankArgumentException ex) {
        log.warn("Blank argument: {}", ex.getArgumentName());
        return ResponseEntity.status(ex.getStatus())
                .body(new AppResponse<>(
                        false,
                        ex.getMessage(),
                        ex.getArgumentName() != null
                                ? Map.of("argument", ex.getArgumentName())
                                : null
                ));
    }

    /**
     * Handles null-argument domain exceptions and includes the offending argument name when present.
     *
     * @param ex exception indicating a null required argument
     * @return error response containing argument metadata if available
     */
    @ExceptionHandler(NullArgumentException.class)
    public ResponseEntity<AppResponse<Object>> handleNullArgument(NullArgumentException ex) {
        log.warn("Null argument: {}", ex.getArgumentName());
        return ResponseEntity.status(ex.getStatus())
                .body(new AppResponse<>(
                        false,
                        ex.getMessage(),
                        ex.getArgumentName() != null
                                ? Map.of("argument", ex.getArgumentName())
                                : null
                ));
    }

    // ---------------------------------------------------------------------
    // Bean validation / request binding
    // ---------------------------------------------------------------------

    /**
     * Handles DTO body validation failures from {@code @Valid} / {@code @Validated}.
     *
     * @param ex validation exception containing field binding errors
     * @return 400 Bad Request with a list of field/message error entries
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<AppResponse<Object>> handleValidation(MethodArgumentNotValidException ex) {
        var errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of(
                        "field", e.getField(),
                        "message", StringUtils.hasText(e.getDefaultMessage())
                                ? e.getDefaultMessage()
                                : "Invalid value"
                ))
                .toList();
        return ResponseEntity.badRequest()
                .body(new AppResponse<>(false, "Validation failed", errors));
    }

    /**
     * Handles controller parameter type conversion failures (e.g., invalid UUID or enum).
     *
     * @param ex type mismatch exception
     * @return 400 Bad Request identifying the invalid parameter
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<AppResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Type mismatch for parameter '{}': {}", ex.getName(), ex.getMessage());
        return ResponseEntity.badRequest()
                .body(AppResponse.error("Invalid value for parameter '" + ex.getName() + "'"));
    }

    /**
     * Handles requests missing a required query, header, or form parameter.
     *
     * @param ex missing parameter exception
     * @return 400 Bad Request identifying the missing parameter
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<AppResponse<Void>> handleMissingParameter(MissingServletRequestParameterException ex) {
        log.warn("Missing required parameter '{}'", ex.getParameterName());
        return ResponseEntity.badRequest()
                .body(AppResponse.error("Missing required parameter '" + ex.getParameterName() + "'"));
    }

    /**
     * Handles method-level or query/path constraint violations.
     *
     * @param ex Bean Validation constraint violation exception
     * @return 400 Bad Request with a generic validation failure message
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<AppResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        log.warn("Constraint violation: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(AppResponse.error("Validation failed"));
    }

    /**
     * Handles illegal argument errors thrown during request processing.
     *
     * @param ex illegal argument exception
     * @return 400 Bad Request with the exception message or a fallback
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<AppResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("Illegal argument: {}", ex.getMessage());
        return ResponseEntity.badRequest()
                .body(AppResponse.error(
                        StringUtils.hasText(ex.getMessage())
                                ? ex.getMessage()
                                : "Invalid argument"
                ));
    }

    /**
     * Handles malformed JSON or unreadable request bodies.
     *
     * @param ex HTTP message conversion exception
     * @return 400 Bad Request instructing the caller to verify JSON syntax
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<AppResponse<Void>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        log.debug("JSON parsing error", ex);
        return ResponseEntity.badRequest()
                .body(AppResponse.error("Invalid request body. Please check JSON format."));
    }

    /**
     * Handles requests with an unsupported {@code Content-Type}.
     *
     * @param ex unsupported media type exception
     * @return 415 Unsupported Media Type response
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<AppResponse<Void>> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(AppResponse.error("Unsupported media type"));
    }

    // ---------------------------------------------------------------------
    // Security
    // ---------------------------------------------------------------------

    /**
     * Handles authorization failures for authenticated users lacking required permissions.
     *
     * @param ex access denied exception
     * @return 403 Forbidden response
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<AppResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(AppResponse.error("Access denied"));
    }

    /**
     * Handles unauthenticated or failed authentication attempts.
     *
     * @param ex authentication exception
     * @return 401 Unauthorized response
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<AppResponse<Void>> handleAuthentication(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(AppResponse.error("Authentication required"));
    }

    // ---------------------------------------------------------------------
    // Routing / HTTP method
    // ---------------------------------------------------------------------

    /**
     * Handles requests targeting an endpoint with an unsupported HTTP method.
     *
     * @param ex method not supported exception
     * @return 405 Method Not Allowed response preserving the {@code Allow} headers
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<AppResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("Method not allowed: {}", ex.getMethod());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .headers(ex.getHeaders())
                .body(AppResponse.error("Method not allowed"));
    }

    /**
     * Handles unmatched routes and missing static resources.
     *
     * @param ex routing or static resource exception
     * @return 404 Not Found response
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<AppResponse<Void>> handleRouteNotFound(Exception ex) {
        log.warn("Route not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(AppResponse.error("Resource not found"));
    }

    // ---------------------------------------------------------------------
    // Third-party integrations & persistence
    // ---------------------------------------------------------------------

    /**
     * Handles errors returned by or raised during Wompi payment gateway calls.
     *
     * @param ex Wompi integration exception
     * @return error response including provider and Wompi error code metadata
     */
    @ExceptionHandler(WompiException.class)
    public ResponseEntity<AppResponse<Object>> handleWompiException(WompiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(new AppResponse<>(
                        false,
                        ex.getMessage(),
                        Map.of(
                                "provider", "WOMPI",
                                "code", ex.getWompiCode()
                        )
                ));
    }

    /**
     * Handles database constraint conflicts (unique keys, foreign keys, check constraints).
     *
     * @param ex Spring data integrity violation exception
     * @return 409 Conflict response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<AppResponse<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(AppResponse.error("The operation conflicts with existing data"));
    }

    /**
     * Handles invalid Spring Data sort or query property references.
     *
     * @param ex property reference exception
     * @return 400 Bad Request response
     */
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<AppResponse<Void>> handlePropertyReference(PropertyReferenceException ex) {
        log.warn("Invalid property: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(AppResponse.error("Invalid property in request"));
    }

    // ---------------------------------------------------------------------
    // Catch-all
    // ---------------------------------------------------------------------

    /**
     * Fallback handler for unexpected errors to prevent leaking internal stack details.
     *
     * @param ex unhandled exception
     * @return 500 Internal Server Error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<AppResponse<Void>> handleGenericException(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(AppResponse.error("Something went wrong"));
    }
}