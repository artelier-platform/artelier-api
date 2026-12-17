package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.BlankArgumentException;
import com.artelier.api.shared.exception.NullArgumentException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArgumentsTest {

    @Test
    void requireNonNull_ok_returnsValue() {
        assertThat(Arguments.requireNonNull("x", "name")).isEqualTo("x");
    }

    @Test
    void requireNonNull_null_throws() {
        assertThatThrownBy(() -> Arguments.requireNonNull(null, "name"))
                .isInstanceOf(NullArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void requireNonBlank_ok() {
        assertThatCode(() -> Arguments.requireNonBlank("ok", "name"))
                .doesNotThrowAnyException();
    }

    @Test
    void requireNonBlank_null_throws() {
        assertThatThrownBy(() -> Arguments.requireNonBlank(null, "name"))
                .isInstanceOf(BlankArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void requireNonBlank_blank_throws() {
        assertThatThrownBy(() -> Arguments.requireNonBlank("   ", "name"))
                .isInstanceOf(BlankArgumentException.class)
                .hasMessageContaining("name");
    }
}