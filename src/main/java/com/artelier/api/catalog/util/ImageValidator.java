package com.artelier.api.catalog.util;

import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Utility for validating uploaded image files before sending them to
 * Cloudinary.
 *
 * <p>Two layers of validation are applied:</p>
 * <ol>
 *   <li>The {@code Content-Type} header must start with {@code image/}.</li>
 *   <li>The first bytes of the file are inspected to confirm a known image
 *       signature (JPEG, PNG, GIF or WEBP). This mitigates clients that lie
 *       about the content type.</li>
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

    private ImageValidator() {
        // Utility class
    }

    /**
     * Validates the given file, throwing an {@link ArtelierException} when the
     * file is empty, exceeds {@link #MAX_BYTES}, is not declared as an image,
     * or does not match a known image signature.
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

        byte[] header = readHeader(file);
        if (!isKnownImage(header)) {
            throw ArtelierException.badRequest(
                    "Unsupported image format. Use JPG, PNG, WEBP, or GIF");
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
     * Returns whether the header matches a supported image signature.
     */
    private static boolean isKnownImage(byte[] header) {
        if (header.length < HEADER_LENGTH) {
            return false;
        }

        boolean jpeg =
                (header[0] & 0xFF) == 0xFF
                        && (header[1] & 0xFF) == 0xD8
                        && (header[2] & 0xFF) == 0xFF;

        boolean png =
                (header[0] & 0xFF) == 0x89
                        && header[1] == 'P'
                        && header[2] == 'N'
                        && header[3] == 'G';

        boolean gif =
                header[0] == 'G'
                        && header[1] == 'I'
                        && header[2] == 'F'
                        && header[3] == '8';

        boolean webp =
                header[0] == 'R'
                        && header[1] == 'I'
                        && header[2] == 'F'
                        && header[3] == 'F'
                        && header[8] == 'W'
                        && header[9] == 'E'
                        && header[10] == 'B'
                        && header[11] == 'P';

        return jpeg || png || gif || webp;
    }
}