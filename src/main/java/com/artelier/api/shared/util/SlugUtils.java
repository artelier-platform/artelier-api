package com.artelier.api.shared.util;

import com.artelier.api.shared.exception.ArtelierException;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Utility methods for generating URL-friendly slugs from human-readable names.
 *
 * <p>Slugs are produced by transliterating accents, lowercasing, collapsing
 * every run of non-alphanumeric characters into a single hyphen, and trimming
 * leading/trailing hyphens. The result contains only {@code a-z}, {@code 0-9}
 * and {@code -}.</p>
 *
 * <p>These methods are pure and stateless; they do not check uniqueness against
 * any data store. Callers that need a unique slug must combine
 * {@link #baseSlug(String)} with their own uniqueness strategy.</p>
 */
public final class SlugUtils {

    private static final String SEPARATOR = "-";

    private SlugUtils() {
        // utility class
    }

    /**
     * Builds the base slug for the given human-readable name.
     *
     * @param name the source name; may be {@code null}
     * @return the normalized slug, never blank
     * @throws ArtelierException with {@code 400 Bad Request} if the name contains
     *         no letters or digits after normalization
     */
    public static String baseSlug(String name) {
        String normalized = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", SEPARATOR)
                .replaceAll("^-", "")
                .replaceAll("-$", "");

        if (normalized.isEmpty()) {
            throw ArtelierException.badRequest("The name must contain letters or digits");
        }
        return normalized;
    }
}