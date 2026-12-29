package com.artelier.api.shared.exception;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import com.artelier.api.integration.wompi.exception.WompiException;
import com.artelier.api.shared.dto.AppResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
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

@Slf4j
@RestControllerAdvice
@SuppressWarnings("unused")
public class GlobalExceptionHandler {

    // ---------------------------------------------------------------------
    // Artelier domain exceptions
    // ---------------------------------------------------------------------

    /**
     * Handles every {@link ArtelierException} subtype that does not have a more
     * specific handler below (e.g. {@link BlankArgumentException} is picked up
     * by its dedicated handler first because Spring resolves by specificity,
     * not by declaration order).
     */
    @ExceptionHandler(ArtelierException.class)
    public ResponseEntity<AppResponse<Void>> handleArtelierException(ArtelierException ex) {
        return ResponseEntity.status(ex.getStatus()).body(AppResponse.error(ex.getMessage()));
    }

    /**
     * Handles blank required arguments (null, empty or whitespace-only strings).
     * Returns HTTP 400 and exposes the offending argument name in the error body.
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
     * Handles null required arguments. {@link NullArgumentException} extends
     * {@link IllegalArgumentException} (not {@link ArtelierException}), so it
     * needs its own handler to avoid falling through to the generic 500 path.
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
     * Handles path variables or query parameters that cannot be converted to the
     * expected type (e.g. an invalid UUID or a non-numeric int).
     * The rejected value is intentionally not echoed back to the client.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<AppResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Type mismatch for parameter '{}': {}", ex.getName(), ex.getMessage());
        return ResponseEntity.badRequest()
                .body(AppResponse.error("Invalid value for parameter '" + ex.getName() + "'"));
    }

    /**
     * Handles required query parameters that are not present in the request.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<AppResponse<Void>> handleMissingParameter(MissingServletRequestParameterException ex) {
        log.warn("Missing required parameter '{}'", ex.getParameterName());
        return ResponseEntity.badRequest()
                .body(AppResponse.error("Missing required parameter '" + ex.getParameterName() + "'"));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<AppResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        log.warn("Constraint violation: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(AppResponse.error("Validation failed"));
    }

    /**
     * Safety net for plain {@link IllegalArgumentException}s that have not yet
     * been migrated to {@link ArtelierException} subtypes. Prevents them from
     * surfacing as HTTP 500. Once all call sites use the {@code Arguments}
     * helpers, this handler can stay as a defensive fallback.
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

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<AppResponse<Void>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        log.debug("JSON parsing error", ex);
        return ResponseEntity.badRequest()
                .body(AppResponse.error("Invalid request body. Please check JSON format."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<AppResponse<Void>> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(AppResponse.error("Unsupported media type"));
    }

    // ---------------------------------------------------------------------
    // Security
    // ---------------------------------------------------------------------

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<AppResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(AppResponse.error("Access denied"));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<AppResponse<Void>> handleAuthentication(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(AppResponse.error("Authentication required"));
    }

    // ---------------------------------------------------------------------
    // Routing / HTTP method
    // ---------------------------------------------------------------------

    /**
     * Handles requests that use an HTTP method the route does not support. Keeps the
     * {@code Allow} header that Spring computes so clients know which methods are valid.
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<AppResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("Method not allowed: {}", ex.getMethod());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .headers(ex.getHeaders())
                .body(AppResponse.error("Method not allowed"));
    }

    /**
     * Handles requests whose path has no controller or static resource behind it.
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<AppResponse<Void>> handleRouteNotFound(Exception ex) {
        log.warn("Route not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(AppResponse.error("Resource not found"));
    }

    // ---------------------------------------------------------------------
    // Third-party integrations
    // ---------------------------------------------------------------------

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

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<AppResponse<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(AppResponse.error("The operation conflicts with existing data"));
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<AppResponse<Void>> handlePropertyReference(PropertyReferenceException ex) {
        log.warn("Invalid property: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(AppResponse.error("Invalid property in request"));
    }

    // ---------------------------------------------------------------------
    // Catch-all (kept last for readability; Spring resolves by specificity)
    // ---------------------------------------------------------------------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<AppResponse<Void>> handleGenericException(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(AppResponse.error("Something went wrong"));
    }
}