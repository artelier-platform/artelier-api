package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.BlankArgumentException;
import com.artelier.api.shared.exception.NullArgumentException;

/**
 * Small collection of argument-validation helpers used across the codebase.
 *
 * <p>Centralizes the "required argument" contract: a {@code null} value is a
 * caller error and surfaces as {@link NullArgumentException}, while an empty
 * or whitespace-only string surfaces as {@link BlankArgumentException}
 * (both mapped to HTTP 400), not as a generic {@link NullPointerException}
 * or {@link IllegalArgumentException}.</p>
 */
public final class Arguments {

    private Arguments() {
        // utility class
    }

    /**
     * Fails fast with {@link NullArgumentException} when {@code value} is {@code null}.
     *
     * @param value the argument to check
     * @param name  the argument name used in the exception message
     * @param <T>   the argument type
     * @return the same {@code value}, so calls can be inlined
     * @throws NullArgumentException if {@code value} is {@code null}
     */
    public static <T> T requireNonNull(T value, String name) {
        if (value == null) {
            throw NullArgumentException.forArgument(name);
        }
        return value;
    }

    /**
     * Fails fast with {@link BlankArgumentException} when {@code value} is
     * {@code null}, empty, or contains only whitespace.
     *
     * <p>This is the string-specific counterpart of
     * {@link #requireNonNull(Object, String)}: it covers the common
     * "blank input" caller error in one call.</p>
     *
     * @param value the string argument to check
     * @param name  the argument name used in the exception message
     * @throws BlankArgumentException if {@code value} is {@code null}, empty, or blank
     */
    public static void requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw BlankArgumentException.forArgument(name);
        }
    }
}