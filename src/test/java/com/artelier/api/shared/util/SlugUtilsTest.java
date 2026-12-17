package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlugUtilsTest {

    @Test
    void baseSlug_normal() {
        assertThat(SlugUtils.baseSlug("Ceramics")).isEqualTo("ceramics");
    }

    @Test
    void baseSlug_accentsAndSymbols() {
        assertThat(SlugUtils.baseSlug("Cerámica & Barro")).isEqualTo("ceramica-barro");
    }

    @Test
    void baseSlug_leadingTrailingDashesTrimmed() {
        assertThat(SlugUtils.baseSlug("--Hola--")).isEqualTo("hola");
    }

    @Test
    void baseSlug_multipleSpacesCollapsed() {
        assertThat(SlugUtils.baseSlug("A   B   C")).isEqualTo("a-b-c");
    }

    @Test
    void baseSlug_digitsKept() {
        assertThat(SlugUtils.baseSlug("A1 B2")).isEqualTo("a1-b2");
    }

    @Test
    void baseSlug_null_throws() {
        assertThatThrownBy(() -> SlugUtils.baseSlug(null))
                .isInstanceOf(ArtelierException.class);
    }

    @Test
    void baseSlug_empty_throws() {
        assertThatThrownBy(() -> SlugUtils.baseSlug(""))
                .isInstanceOf(ArtelierException.class);
    }

    @Test
    void baseSlug_onlySymbols_throws() {
        assertThatThrownBy(() -> SlugUtils.baseSlug("!!!"))
                .isInstanceOf(ArtelierException.class);
    }
}