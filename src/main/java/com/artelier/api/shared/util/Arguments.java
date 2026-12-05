package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.NullArgumentException;

/**
 * Small collection of argument-validation helpers used across the codebase.
 *
 * <p>Centralizes the "required argument" contract: a {@code null} value is a
 * caller error and surfaces as {@link NullArgumentException} (mapped to HTTP 400),
 * not as a generic {@link NullPointerException}.</p>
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
}