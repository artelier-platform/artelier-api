package com.artelier.api.shared.exception;

import com.artelier.api.shared.dto.AppResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("UploadExceptionHandler")
class UploadExceptionHandlerTest {

    private final UploadExceptionHandler handler = new UploadExceptionHandler();

    @Test
    @DisplayName("file too large: 413 with a fixed message")
    void maxUploadSize() {
        var response = handler.handleMaxUploadSize(new MaxUploadSizeExceededException(1_048_576L));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(response.getBody()).usingRecursiveComparison()
                .isEqualTo(AppResponse.error("File exceeds the maximum allowed size"));
    }

    @Test
    @DisplayName("missing multipart part: 400 naming the part")
    void missingPart() {
        var response = handler.handleMissingPart(new MissingServletRequestPartException("file"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).usingRecursiveComparison()
                .isEqualTo(AppResponse.error("Missing required part 'file'"));
    }

    @Test
    @DisplayName("runs before GlobalExceptionHandler, whose catch-all would turn uploads errors into 500")
    void hasHighestPrecedence() {
        Order order = UploadExceptionHandler.class.getAnnotation(Order.class);

        assertThat(order).isNotNull();
        assertThat(order.value()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
    }
}