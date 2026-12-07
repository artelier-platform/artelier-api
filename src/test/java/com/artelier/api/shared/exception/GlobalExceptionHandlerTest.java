package com.artelier.api.shared.exception;

import com.artelier.api.integration.wompi.exception.WompiException;
import com.artelier.api.shared.dto.AppResponse;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpInputMessage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Plain unit tests: the handler methods are invoked directly, no Spring context.
 * Bodies are compared with the same {@link AppResponse} factories the handler uses,
 * so the tests pin status codes and messages without depending on its accessors.
 */
@DisplayName("GlobalExceptionHandler")
class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    @SuppressWarnings("unused")
    private void anyEndpoint(String param) {
        // only used to build a MethodParameter
    }

    private MethodParameter methodParameter() throws NoSuchMethodException {
        return new MethodParameter(
                getClass().getDeclaredMethod("anyEndpoint", String.class), 0);
    }

    private static void assertResponse(ResponseEntity<?> response, HttpStatus status, Object expectedBody) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).usingRecursiveComparison().isEqualTo(expectedBody);
    }

    // ---------------------------------------------------------------------
    // Artelier domain exceptions
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("ArtelierException: uses its own status and message")
    void artelierException() {
        var response = handler.handleArtelierException(ArtelierException.conflict("duplicated"));

        assertResponse(response, HttpStatus.CONFLICT, AppResponse.error("duplicated"));
    }

    @Test
    @DisplayName("BlankArgumentException: 400 and the argument name in the body")
    void blankArgument() {
        var response = handler.handleBlankArgument(BlankArgumentException.forArgument("token"));

        assertResponse(response, HttpStatus.BAD_REQUEST,
                new AppResponse<>(false, "token must not be blank", Map.of("argument", "token")));
    }

    @Test
    @DisplayName("BlankArgumentException without a name: no data in the body")
    void blankArgumentWithoutName() {
        var response = handler.handleBlankArgument(BlankArgumentException.forArgument(null));

        assertResponse(response, HttpStatus.BAD_REQUEST,
                new AppResponse<>(false, "null must not be blank", null));
    }

    @Test
    @DisplayName("NullArgumentException: 400 and the argument name in the body")
    void nullArgument() {
        var response = handler.handleNullArgument(NullArgumentException.forArgument("emailId"));

        assertResponse(response, HttpStatus.BAD_REQUEST,
                new AppResponse<>(false, "emailId must not be null", Map.of("argument", "emailId")));
    }

    @Test
    @DisplayName("NullArgumentException without a name: no data in the body")
    void nullArgumentWithoutName() {
        var response = handler.handleNullArgument(NullArgumentException.forArgument(null));

        assertResponse(response, HttpStatus.BAD_REQUEST,
                new AppResponse<>(false, "null must not be null", null));
    }

    // ---------------------------------------------------------------------
    // Bean validation / request binding
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("MethodArgumentNotValidException: 400 with one entry per field error")
    void validation() throws Exception {
        var bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "name", "must not be blank"));
        bindingResult.addError(new FieldError(
                "request", "price", null, false, null, null, "price is required"));
        bindingResult.addError(new FieldError(
                "request", "stock", null, false, null, null, null));
        bindingResult.addError(new FieldError("request", "color", "  "));
        var ex = new MethodArgumentNotValidException(methodParameter(), bindingResult);

        var response = handler.handleValidation(ex);

        assertResponse(response, HttpStatus.BAD_REQUEST, new AppResponse<>(false, "Validation failed", List.of(
                Map.of("field", "name", "message", "must not be blank"),
                Map.of("field", "price", "message", "price is required"),
                Map.of("field", "stock", "message", "Invalid value"),
                Map.of("field", "color", "message", "Invalid value")
        )));
    }

    @Test
    @DisplayName("MethodArgumentTypeMismatchException: 400, names the parameter and never echoes the value")
    void typeMismatch() throws Exception {
        var ex = new MethodArgumentTypeMismatchException(
                "not-a-uuid", UUID.class, "id", methodParameter(), null);

        var response = handler.handleTypeMismatch(ex);

        assertResponse(response, HttpStatus.BAD_REQUEST,
                AppResponse.error("Invalid value for parameter 'id'"));
        assertThat(String.valueOf(response.getBody())).doesNotContain("not-a-uuid");
    }

    @Test
    @DisplayName("MissingServletRequestParameterException: 400 naming the parameter")
    void missingParameter() {
        var response = handler.handleMissingParameter(
                new MissingServletRequestParameterException("page", "int"));

        assertResponse(response, HttpStatus.BAD_REQUEST,
                AppResponse.error("Missing required parameter 'page'"));
    }

    @Test
    @DisplayName("ConstraintViolationException: 400 with the exception message")
    void constraintViolation() {
        var response = handler.handleConstraintViolation(
                new ConstraintViolationException("size must be positive", Set.of()));

        assertResponse(response, HttpStatus.BAD_REQUEST, AppResponse.error("size must be positive"));
    }

    @Test
    @DisplayName("IllegalArgumentException with message: 400 with that message")
    void illegalArgumentWithMessage() {
        var response = handler.handleIllegalArgument(new IllegalArgumentException("bad input"));

        assertResponse(response, HttpStatus.BAD_REQUEST, AppResponse.error("bad input"));
    }

    @Test
    @DisplayName("IllegalArgumentException without message: 400 with a generic message")
    void illegalArgumentWithoutMessage() {
        var response = handler.handleIllegalArgument(new IllegalArgumentException());

        assertResponse(response, HttpStatus.BAD_REQUEST, AppResponse.error("Invalid argument"));
    }

    @Test
    @DisplayName("HttpMessageNotReadableException: 400 and no parser details leaked")
    void unreadableBody() {
        var ex = new HttpMessageNotReadableException("Unexpected token at line 3", mock(HttpInputMessage.class));

        var response = handler.handleUnreadableBody(ex);

        assertResponse(response, HttpStatus.BAD_REQUEST,
                AppResponse.error("Invalid request body. Please check JSON format."));
    }

    @Test
    @DisplayName("HttpMediaTypeNotSupportedException: 415")
    void unsupportedMediaType() {
        var response = handler.handleUnsupportedMediaType(
                new HttpMediaTypeNotSupportedException("text/plain not supported"));

        assertResponse(response, HttpStatus.UNSUPPORTED_MEDIA_TYPE, AppResponse.error("Unsupported media type"));
    }

    // ---------------------------------------------------------------------
    // Security
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("AccessDeniedException: 403 with a generic message")
    void accessDenied() {
        var response = handler.handleAccessDenied(new AccessDeniedException("secret internal reason"));

        assertResponse(response, HttpStatus.FORBIDDEN, AppResponse.error("Access denied"));
    }

    @Test
    @DisplayName("AuthenticationException: 401 with a generic message")
    void authentication() {
        var response = handler.handleAuthentication(new BadCredentialsException("wrong password for bob"));

        assertResponse(response, HttpStatus.UNAUTHORIZED, AppResponse.error("Authentication required"));
    }

    // ---------------------------------------------------------------------
    // Routing / HTTP method
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("HttpRequestMethodNotSupportedException: 405 and keeps the Allow header")
    void methodNotSupported() {
        var ex = new HttpRequestMethodNotSupportedException("POST", List.of("GET", "PUT"));

        var response = handler.handleMethodNotSupported(ex);

        assertResponse(response, HttpStatus.METHOD_NOT_ALLOWED, AppResponse.error("Method not allowed"));
        assertThat(response.getHeaders().getAllow())
                .containsExactlyInAnyOrder(HttpMethod.GET, HttpMethod.PUT);
    }

    @Test
    @DisplayName("NoResourceFoundException: 404 (mocked: its constructors changed across Spring 6.x/7)")
    void noResource() {
        var response = handler.handleRouteNotFound(mock(NoResourceFoundException.class));

        assertResponse(response, HttpStatus.NOT_FOUND, AppResponse.error("Resource not found"));
    }

    @Test
    @DisplayName("NoHandlerFoundException: 404")
    void noHandler() {
        var response = handler.handleRouteNotFound(mock(NoHandlerFoundException.class));

        assertResponse(response, HttpStatus.NOT_FOUND, AppResponse.error("Resource not found"));
    }

    // ---------------------------------------------------------------------
    // Third-party integrations
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("WompiException: always 400 (ignores the exception status) with provider and code")
    void wompi() {
        WompiException ex = WompiException.of(
                "INPUT_VALIDATION_ERROR", "Transaction rejected", HttpStatus.INTERNAL_SERVER_ERROR);

        var response = handler.handleWompiException(ex);

        assertResponse(response, HttpStatus.BAD_REQUEST, new AppResponse<>(
                false, "Transaction rejected",
                Map.of("provider", "WOMPI", "code", "INPUT_VALIDATION_ERROR")));
    }

    // ---------------------------------------------------------------------
    // Catch-all
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("any other Exception: 500 with a generic message and no internal details")
    void genericException() {
        var response = handler.handleGenericException(new IllegalStateException("db password is hunter2"));

        assertResponse(response, HttpStatus.INTERNAL_SERVER_ERROR, AppResponse.error("Something went wrong"));
        assertThat(String.valueOf(response.getBody())).doesNotContain("hunter2");
    }
}