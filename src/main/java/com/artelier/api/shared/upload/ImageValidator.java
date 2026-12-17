package com.artelier.api.shared.upload;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Utility for validating uploaded image files before sending them to
 * Cloudinary.
 *
 * <p>Three layers of validation are applied:</p>
 * <ol>
 *   <li>The {@code Content-Type} header must start with {@code image/}.</li>
 *   <li>The first bytes of the file must match a full, known signature
 *       (JPEG, PNG, GIF87a/GIF89a or WEBP).</li>
 *   <li>The declared content type must agree with the format detected from
 *       the bytes (so a PNG cannot be uploaded as {@code image/jpeg}, and
 *       {@code image/svg+xml} is never accepted).</li>
 * </ol>
 *
 * <p>Validation failures are reported as
 * {@link ArtelierException#badRequest(String) bad-request} exceptions so the
 * global exception handler returns a consistent error payload.</p>
 */
public final class ImageValidator {

    /**
     * Maximum allowed file size for a single image: 5 MB.
     */
    public static final long MAX_BYTES = 5L * 1024 * 1024;

    private static final int HEADER_LENGTH = 12;

    private enum Format { JPEG, PNG, GIF, WEBP }

    private ImageValidator() {
        // Utility class
    }

    /**
     * Validates the given file, throwing an {@link ArtelierException} when the
     * file is empty, exceeds {@link #MAX_BYTES}, is not declared as an image,
     * does not match a known image signature, or its declared type disagrees
     * with its real content.
     *
     * @param file the file to validate; may be {@code null}
     * @throws ArtelierException with {@code 400 Bad Request} on any validation failure
     */
    public static void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ArtelierException.badRequest("Image file cannot be empty");
        }

        if (file.getSize() > MAX_BYTES) {
            throw ArtelierException.badRequest("Each image must not exceed 5 MB");
        }

        String type = file.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw ArtelierException.badRequest("Only image files are allowed");
        }

        Format detected = detect(readHeader(file));
        if (detected == null) {
            throw ArtelierException.badRequest(
                    "Unsupported image format. Use JPG, PNG, WEBP, or GIF");
        }

        if (declaredFormat(type) != detected) {
            throw ArtelierException.badRequest(
                    "The file content does not match its declared image type");
        }
    }

    /**
     * Reads the first {@value #HEADER_LENGTH} bytes of the file, which is
     * enough to detect all supported image signatures.
     */
    private static byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(HEADER_LENGTH);
        } catch (IOException e) {
            throw ArtelierException.badRequest("Unable to read the image file");
        }
    }

    /**
     * Maps the declared {@code Content-Type} (parameters ignored, case-insensitive)
     * to a supported format, or {@code null} when it is not one.
     */
    private static Format declaredFormat(String contentType) {
        String mime = contentType.toLowerCase(Locale.ROOT);
        int params = mime.indexOf(';');
        if (params >= 0) {
            mime = mime.substring(0, params);
        }
        return switch (mime.trim()) {
            case "image/jpeg", "image/jpg" -> Format.JPEG;
            case "image/png" -> Format.PNG;
            case "image/gif" -> Format.GIF;
            case "image/webp" -> Format.WEBP;
            default -> null;
        };
    }

    /**
     * Detects the format from the full file signature, or returns {@code null}.
     */
    private static Format detect(byte[] h) {
        if (h.length < HEADER_LENGTH) {
            return null;
        }

        if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) {
            return Format.JPEG;
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G'
                && h[4] == 0x0D && h[5] == 0x0A && h[6] == 0x1A && h[7] == 0x0A) {
            return Format.PNG;
        }

        // GIF: "GIF87a" or "GIF89a"
        if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8'
                && (h[4] == '7' || h[4] == '9') && h[5] == 'a') {
            return Format.GIF;
        }

        // WEBP: "RIFF" ???? "WEBP"
        if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') {
            return Format.WEBP;
        }

        return null;
    }
}