package com.artelier.api.integration.cloudinary.exception;

/**
 * Thrown when an interaction with the Cloudinary API fails: reading the
 * uploaded file bytes, calling the uploader, or any other unexpected error
 * surfaced by the Cloudinary SDK.
 *
 * <p>This exception is intentionally unchecked because it represents an
 * infrastructure failure that callers should not be forced to catch; the
 * global exception handler can translate it into an HTTP response if needed.</p>
 */
public class CloudinaryUploadException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates a new {@code CloudinaryUploadException}.
     *
     * @param message human-readable description of the failure
     * @param cause   the underlying cause
     */
    public CloudinaryUploadException(String message, Throwable cause) {
        super(message, cause);
    }
}