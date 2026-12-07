package com.artelier.api.shared.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StringNormalizerTest {

    @Test
    void returnsNullForNull() {
        assertThat(StringNormalizer.normalizeLowerTrim(null)).isNull();
    }

    @Test
    void trimsAndLowercases() {
        assertThat(StringNormalizer.normalizeLowerTrim("  User@Example.COM ")).isEqualTo("user@example.com");
    }
}
