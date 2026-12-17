package com.artelier.api.shared.security;

import org.springframework.util.AntPathMatcher;

import java.util.List;

/**
 * Utility class for evaluating HTTP request paths against arrays of Ant-style path patterns
 * using Spring's {@link AntPathMatcher}.
 *
 * <p>Ant patterns support {@code ?} (single character), {@code *} (zero or more
 * characters within a path segment), and {@code **} (zero or more path segments).
 * For example, {@code /auth/**} matches {@code /auth/login},
 * {@code /auth/refresh}, and {@code /auth/anything/nested}.</p>
 *
 * <p>The class is stateless and thread-safe. {@link AntPathMatcher} is itself
 * thread-safe for matching (its internal cache is not used here since we create a
 * single shared instance and never call {@code setCachePatterns(true)}).</p>
 */
public final class SecurityPathMatcher {

    /**
     * Spring utility for matching Ant-style path patterns (e.g., {@code /auth/**}).
     */
    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    /**
     * Private constructor to prevent instantiation of this utility class.
     */
    private SecurityPathMatcher() {
    }

    /**
     * Checks whether the specified path matches any of the provided Ant-style route patterns.
     *
     * <p>The comparison is exact against each pattern in turn; the method returns on
     * the first match, so the cost is proportional to the position of the match in
     * the list for matching paths, and to the list size for non-matching ones.</p>
     *
     * @param patterns a collection of Ant-style path patterns to test against;
     *                 must not be {@code null}
     * @param path     the request path to evaluate; must not be {@code null}
     * @return {@code true} if the path matches at least one pattern; {@code false} otherwise
     */
    public static boolean matchesAny(List<String> patterns, String path) {
        return patterns.stream().anyMatch(p -> MATCHER.match(p, path));
    }
}
