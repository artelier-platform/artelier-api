package com.artelier.api.catalog.util;

import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Specification of {@link ImageValidator}.
 *
 * <p>Contract: only real JPEG, PNG, GIF (87a/89a) and WEBP images are accepted, the declared
 * content type must be consistent with the real file signature, and nothing larger than 5 MB
 * gets through. SVG and any other format are rejected (SVG can carry scripts).</p>
 */
@DisplayName("ImageValidator")
class ImageValidatorTest {

    private static final String EMPTY = "Image file cannot be empty";
    private static final String TOO_BIG = "Each image must not exceed 5 MB";
    private static final String NOT_AN_IMAGE = "Only image files are allowed";
    private static final String UNSUPPORTED = "Unsupported image format. Use JPG, PNG, WEBP, or GIF";
    private static final String UNREADABLE = "Unable to read the image file";

    private static final String SOURCE = "com.artelier.api.catalog.util.ImageValidatorTest#";

    // ------------------------------------------------------------------ fixtures

    private static byte[] pad(int... values) {
        byte[] out = new byte[64];
        for (int i = 0; i < values.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    static byte[] jpeg() {
        return pad(0xFF, 0xD8, 0xFF, 0xE0);
    }

    static byte[] png() {
        return pad(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
    }

    static byte[] gif89a() {
        return pad('G', 'I', 'F', '8', '9', 'a');
    }

    static byte[] gif87a() {
        return pad('G', 'I', 'F', '8', '7', 'a');
    }

    static byte[] webp() {
        return pad('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P');
    }

    static byte[] svg() {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);
    }

    private static MultipartFile file(String contentType, byte[] bytes) {
        return new MockMultipartFile("image", "photo.bin", contentType, bytes);
    }

    private static ArtelierException rejected(MultipartFile file) {
        ArtelierException exception = assertThrows(ArtelierException.class, () -> ImageValidator.validate(file));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        return exception;
    }

    private static void assertRejected(MultipartFile file, String message) {
        assertEquals(message, rejected(file).getMessage());
    }

    // ------------------------------------------------------------------ sources

    static Stream<Arguments> validImages() {
        return Stream.of(
                arguments("image/jpeg", jpeg()),
                arguments("image/png", png()),
                arguments("image/gif", gif89a()),
                arguments("image/gif", gif87a()),
                arguments("image/webp", webp()),
                arguments("IMAGE/PNG", png())
        );
    }

    static Stream<Arguments> invalidSignatures() {
        return Stream.of(
                arguments("image/png", "random bytes", pad(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)),
                arguments("image/png", "all zeros", new byte[64]),
                arguments("image/png", "PNG header cut at 11 bytes", Arrays.copyOf(png(), 11)),
                arguments("image/png", "PNG header cut at 4 bytes", new byte[]{(byte) 0x89, 'P', 'N', 'G'}),
                arguments("image/png", "wrong first PNG byte", pad(0x00, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)),
                arguments("image/png", "PNG without the CRLF/EOF part of the signature",
                        pad(0x89, 'P', 'N', 'G', 0, 0, 0, 0)),
                arguments("image/jpeg", "JPEG FF D8 without third FF", pad(0xFF, 0xD8, 0x00)),
                arguments("image/gif", "GIF79a", pad('G', 'I', 'F', '7', '9', 'a')),
                arguments("image/gif", "GIF88a", pad('G', 'I', 'F', '8', '8', 'a')),
                arguments("image/webp", "RIFX container", pad('R', 'I', 'F', 'X', 0, 0, 0, 0, 'W', 'E', 'B', 'P')),
                arguments("image/webp", "RIFF/WAVE (audio)", pad('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E')),
                arguments("image/webp", "RIFF/AVI", pad('R', 'I', 'F', 'F', 0, 0, 0, 0, 'A', 'V', 'I', ' '))
        );
    }

    static Stream<Arguments> declaredTypeDoesNotMatchContent() {
        return Stream.of(
                arguments("image/png", "JPEG bytes", jpeg()),
                arguments("image/jpeg", "PNG bytes", png()),
                arguments("image/gif", "WEBP bytes", webp()),
                arguments("image/webp", "GIF bytes", gif89a()),
                arguments("image/png", "SVG bytes", svg()),
                arguments("image/svg+xml", "SVG bytes", svg()),
                arguments("image/svg+xml", "PNG bytes", png()),
                arguments("image/bmp", "BMP bytes", pad('B', 'M')),
                arguments("image/tiff", "TIFF bytes", pad('I', 'I', 42, 0)),
                arguments("image/x-icon", "ICO bytes", pad(0, 0, 1, 0))
        );
    }

    // ------------------------------------------------------------------ presence

    @Nested
    @DisplayName("presence")
    class Presence {

        @Test
        @DisplayName("null file is rejected as empty")
        void nullFile() {
            ArtelierException exception = assertThrows(ArtelierException.class, () -> ImageValidator.validate(null));
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
            assertEquals(EMPTY, exception.getMessage());
        }

        @Test
        @DisplayName("zero-byte file is rejected as empty even with an image content type")
        void zeroBytes() {
            assertRejected(file("image/png", new byte[0]), EMPTY);
        }
    }

    // ------------------------------------------------------------------ size

    @Nested
    @DisplayName("size")
    class Size {

        private byte[] pngOfSize(long size) {
            byte[] bytes = new byte[(int) size];
            System.arraycopy(png(), 0, bytes, 0, 12);
            return bytes;
        }

        @Test
        @DisplayName("a 5 MB image (limit included) is accepted")
        void exactlyMaxIsAccepted() {
            assertDoesNotThrow(() -> ImageValidator.validate(file("image/png", pngOfSize(ImageValidator.MAX_BYTES))));
        }

        @Test
        @DisplayName("one byte over 5 MB is rejected")
        void oneByteOverIsRejected() {
            assertRejected(file("image/png", pngOfSize(ImageValidator.MAX_BYTES + 1)), TOO_BIG);
        }

        @Test
        @DisplayName("the limit is exactly 5 MB")
        void limitIsFiveMegabytes() {
            assertEquals(5L * 1024 * 1024, ImageValidator.MAX_BYTES);
        }
    }

    // ------------------------------------------------------------------ declared content type

    @Nested
    @DisplayName("declared content type")
    class DeclaredContentType {

        @ParameterizedTest(name = "[{0}] is rejected")
        @NullSource
        @ValueSource(strings = {"", " ", "application/pdf", "application/octet-stream", "text/image",
                "video/mp4", "image", "imagepng", "text/plain"})
        @DisplayName("anything that is not image/* is rejected, even if the bytes are a real PNG")
        void notAnImage(String contentType) {
            assertRejected(file(contentType, png()), NOT_AN_IMAGE);
        }

        @Test
        @DisplayName("the content type is checked before the signature")
        void contentTypeBeforeSignature() {
            assertRejected(file("application/pdf", new byte[64]), NOT_AN_IMAGE);
        }
    }

    // ------------------------------------------------------------------ signatures

    @Nested
    @DisplayName("signature")
    class Signature {

        @ParameterizedTest(name = "{0} is accepted")
        @MethodSource(SOURCE + "validImages")
        @DisplayName("real JPEG, PNG, GIF (87a and 89a) and WEBP files are accepted")
        void validImagesAreAccepted(String contentType, byte[] bytes) {
            assertDoesNotThrow(() -> ImageValidator.validate(file(contentType, bytes)));
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource(SOURCE + "invalidSignatures")
        @DisplayName("broken, truncated or look-alike signatures are rejected")
        void invalidSignaturesAreRejected(String contentType, String label, byte[] bytes) {
            assertRejected(file(contentType, bytes), UNSUPPORTED);
        }

        @ParameterizedTest(name = "declared {0} with {1}")
        @MethodSource(SOURCE + "declaredTypeDoesNotMatchContent")
        @DisplayName("the declared type must match the real content; SVG and other formats are rejected")
        void declaredTypeMustMatchContent(String contentType, String label, byte[] bytes) {
            rejected(file(contentType, bytes));
        }
    }

    // ------------------------------------------------------------------ stream failures

    @Nested
    @DisplayName("stream failures")
    class StreamFailures {

        @Test
        @DisplayName("an IOException while reading is reported as 400, not as a server error")
        void ioExceptionIsBadRequest() throws IOException {
            MultipartFile file = mock(MultipartFile.class);
            when(file.isEmpty()).thenReturn(false);
            when(file.getSize()).thenReturn(1024L);
            when(file.getContentType()).thenReturn("image/png");
            when(file.getInputStream()).thenThrow(new IOException("read failure"));

            assertRejected(file, UNREADABLE);
        }
    }
}