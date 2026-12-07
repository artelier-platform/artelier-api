package com.artelier.api.shared.util;

import java.util.Locale;

public class StringNormalizer {

    private StringNormalizer() {
        // Prevent instantiation
    }

    /**
     * Normalizes general text by trimming surrounding whitespace and converting
     * it to lowercase using {@link Locale#ROOT}.
     *
     * @param value raw text value; may be {@code null}
     * @return normalized text, or {@code null} if {@code value} is {@code null}
     */
    public static String normalizeLowerTrim(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
