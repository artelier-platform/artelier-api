package com.artelier.api.shared.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Set;

/**
 * Utility that sanitizes a client-supplied {@link Pageable} before it reaches the
 * persistence layer.
 *
 * <p>Two protections are applied:</p>
 * <ul>
 *   <li><strong>Sort allow-list.</strong> Only properties present in the supplied
 *       {@code allowedSort} set are kept. This prevents clients from sorting by
 *       arbitrary columns (e.g. {@code password_hash}) and from probing the schema
 *       through error messages or timing.</li>
 *   <li><strong>Page-size clamp.</strong> The requested size is clamped to
 *       {@code [1, 100]} so a client cannot request an unbounded page (which would
 *       amount to a DoS by forcing the server to load the whole table).</li>
 * </ul>
 *
 * <p>If none of the requested sort properties survive the allow-list, the supplied
 * {@code fallback} sort is applied. The page number is passed through unchanged;
 * out-of-range pages yield an empty page downstream, which is the standard Spring
 * Data behavior.</p>
 *
 * <p><strong>Java version.</strong> Uses {@link Math#clamp(long, int, int)}, available
 * from Java 21 onward. On older JDKs, replace with
 * {@code Math.min(Math.max(size, 1), MAX_SIZE)}.</p>
 *
 * @see Pageable
 * @see PageRequest
 */
public final class PageSanitizer {

    /**
     * Maximum page size enforced on every sanitized {@link Pageable}. Chosen to be
     * small enough to bound memory and query cost, large enough for any reasonable
     * UI table.
     */
    private static final int MAX_SIZE = 100;

    private PageSanitizer() {}

    /**
     * Returns a sanitized {@link Pageable} with the sort filtered by
     * {@code allowedSort} and the page size clamped to {@code [1, 100]}.
     *
     * <p>Order of operations:</p>
     * <ol>
     *   <li>Filter the incoming sort orders, keeping only those whose property is in
     *       {@code allowedSort}.</li>
     *   <li>If no orders survive, use {@code fallback}.</li>
     *   <li>Clamp the page size to {@code [1, MAX_SIZE]}.</li>
     *   <li>Rebuild the {@link Pageable} with the sanitized sort and size, keeping
     *       the page number.</li>
     * </ol>
     *
     * <p>The method never returns {@code null} and never throws for valid inputs;
     * callers can rely on receiving a usable {@link Pageable}.</p>
     *
     * @param pageable    the client-supplied pageable; must not be {@code null}
     * @param allowedSort the set of property names that may be sorted on; must not
     *                    be {@code null}, may be empty (in which case every sort is
     *                    dropped and {@code fallback} is used)
     * @param fallback    the sort to apply when no requested sort survives; must not
     *                    be {@code null}
     * @return a new, sanitized {@link Pageable}; never {@code null}
     * @throws IllegalArgumentException if {@code pageable}, {@code allowedSort} or
     *                                  {@code fallback} is {@code null}
     */
    public static Pageable sanitize(Pageable pageable, Set<String> allowedSort, Sort fallback) {
        if (pageable == null) {
            throw new IllegalArgumentException("Pageable cannot be null");
        }
        if (allowedSort == null) {
            throw new IllegalArgumentException("Allowed sort set cannot be null");
        }
        if (fallback == null) {
            throw new IllegalArgumentException("Fallback sort cannot be null");
        }

        List<Sort.Order> orders = pageable.getSort().stream()
                .filter(o -> allowedSort.contains(o.getProperty()))
                .toList();
        Sort sort = orders.isEmpty() ? fallback : Sort.by(orders);
        int size = Math.clamp(pageable.getPageSize(), 1, MAX_SIZE);
        return PageRequest.of(pageable.getPageNumber(), size, sort);
    }
}