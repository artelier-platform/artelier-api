package com.artelier.api.catalog.util;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Helpers for building case-insensitive, accent-insensitive search predicates
 * in JPA criteria queries.
 *
 * <p>Two operations are exposed:</p>
 * <ul>
 *   <li>{@link #toLikePattern(String)} normalizes a user-supplied search term
 *       into a safe {@code %term%} SQL pattern.</li>
 *   <li>{@link #normalized(CriteriaBuilder, Expression)} wraps a column
 *       expression in a database {@code unaccent(...)} call so accented data
 *       matches unaccented search terms.</li>
 * </ul>
 *
 * <p>The {@code unaccent} SQL function must be available in the target database
 * (PostgreSQL ships it as an extension).</p>
 */
public final class SearchTerms {

    /**
     * Escape character used to neutralize SQL wildcards and the escape
     * character itself inside {@code LIKE} patterns.
     */
    public static final char ESCAPE = '\\';

    private static final String LIKE_WILDCARD = "%";

    private SearchTerms() {
        // Utility class
    }

    /**
     * Builds a {@code %term%} pattern from a raw user-supplied string.
     *
     * <p>The string is trimmed, stripped of diacritics, lowercased, and any
     * SQL wildcard ({@code %}, {@code _}) or escape character
     * ({@link #ESCAPE}) is escaped so it is matched literally.</p>
     *
     * @param raw the raw user input; may be {@code null} or blank
     * @return the safe LIKE pattern, or {@code null} when the input is
     *         {@code null} or blank
     */
    public static String toLikePattern(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        normalized = normalized
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return LIKE_WILDCARD + normalized + LIKE_WILDCARD;
    }

    /**
     * Wraps the given column expression in a database {@code unaccent(...)}
     * call after lowercasing it, so it can be compared against a pattern
     * produced by {@link #toLikePattern(String)}.
     *
     * @param cb the JPA {@link CriteriaBuilder} used to build the expression
     * @param e  the column expression to normalize
     * @return the normalized expression
     */
    public static Expression<String> normalized(CriteriaBuilder cb, Expression<String> e) {
        return cb.function("unaccent", String.class, cb.lower(e));
    }
}