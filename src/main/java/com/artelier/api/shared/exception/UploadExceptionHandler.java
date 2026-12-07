package com.artelier.api.shared.exception;

import com.artelier.api.shared.dto.AppResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Translates Spring MVC multipart-upload infrastructure exceptions into the
 * standard {@link AppResponse} error envelope used across the Artelier API.
 *
 * <p>Runs with {@link Ordered#HIGHEST_PRECEDENCE} so that these handlers are
 * evaluated before {@link GlobalExceptionHandler}, whose catch-all
 * {@code Exception} mapping would otherwise turn upload failures into a generic
 * {@code 500}. This is a deliberate precedence override, not an accident: upload
 * errors are client-side and must surface as {@code 413} / {@code 400}, never as
 * a server fault.</p>
 *
 * <p>Note: these are <strong>infrastructure</strong> exceptions raised by Spring
 * MVC, not domain exceptions. They intentionally do not extend
 * {@link ArtelierException} — that hierarchy is reserved for business errors
 * thrown by Artelier code. This handler is the adapter between the two worlds.</p>
 */
@Slf4j
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class UploadExceptionHandler {

    /**
     * Handles requests whose multipart payload exceeds the configured limit.
     *
     * @param ex the Spring exception carrying the exceeded size details
     * @return a {@code 413 Payload Too Large} response
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @SuppressWarnings("unused")
    public ResponseEntity<AppResponse<Void>> handleMaxUploadSize(
            MaxUploadSizeExceededException ex
    )
    {
        log.warn("Upload failed: file exceeds maximum size", ex);
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                .body(AppResponse.error("File exceeds the maximum allowed size"));
    }

    /**
     * Handles multipart requests that are missing a required part.
     *
     * @param ex the Spring exception carrying the missing part name
     * @return a {@code 400 Bad Request} response naming the missing part
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    @SuppressWarnings("unused")
    public ResponseEntity<AppResponse<Void>> handleMissingPart(
            MissingServletRequestPartException ex
    ) {
        log.warn("Upload failed: missing required part", ex);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(AppResponse.error(
                        "Missing required part '" + ex.getRequestPartName() + "'"
                ));
    }
}