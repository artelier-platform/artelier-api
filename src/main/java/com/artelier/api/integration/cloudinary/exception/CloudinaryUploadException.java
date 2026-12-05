package com.artelier.api.integration.cloudinary.exception;

import lombok.Getter;

import java.io.Serial;

/**
 * Thrown when an interaction with the Cloudinary API fails: reading the
 * uploaded file bytes, calling the uploader, or any other unexpected error
 * surfaced by the Cloudinary SDK.
 *
 * <p>This exception is intentionally unchecked because it represents an
 * infrastructure failure that callers should not be forced to catch; the
 * global exception handler can translate it into an HTTP response if needed.</p>
 */
@Getter
public class CloudinaryUploadException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@code CloudinaryUploadException} with a detail message and an
     * underlying cause.
     *
     * @param message human-readable description of the failure; must not be
     *                {@code null}
     * @param cause   the underlying cause; may be {@code null}
     * @return a new {@code CloudinaryUploadException}
     */
    public static CloudinaryUploadException of(String message, Throwable cause) {
        return new CloudinaryUploadException(message, cause);
    }

    /**
     * Creates a new {@code CloudinaryUploadException}.
     *
     * @param message human-readable description of the failure
     * @param cause   the underlying cause; may be {@code null}
     */
    private CloudinaryUploadException(String message, Throwable cause) {
        super(message, cause);
    }
}