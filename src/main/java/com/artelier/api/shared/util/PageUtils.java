package com.artelier.api.shared.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Set;

/**
 * Utility methods for sanitizing client-supplied pagination and sorting.
 *
 * <p>Client-supplied {@link Pageable} values are untrusted: a caller can ask
 * to sort by internal columns, request an unbounded page size, or omit the
 * sort entirely. This utility normalizes them against a per-endpoint
 * {@link PagePolicy}, which declares the sortable properties, the default
 * sort, and the maximum page size for that endpoint.</p>
 *
 * <p>Sanitization does three things:</p>
 * <ol>
 *   <li>Filters the requested sort properties against the policy whitelist,
 *       dropping anything not explicitly allowed.</li>
 *   <li>Applies the policy default sort when no requested property survives
 *       the whitelist, so pagination stays deterministic and consistent
 *       across pages.</li>
 *   <li>Clamps the page size to the policy maximum, preventing unbounded
 *       loads and denial-of-service via oversized pages.</li>
 * </ol>
 *
 * <p>All methods are pure and stateless; this class holds no configuration of
 * its own. The endpoint-specific configuration lives in the {@link PagePolicy}
 * passed by the caller.</p>
 *
 * @see PagePolicy
 */
public final class PageUtils {

    private PageUtils() {
        // utility class
    }

    /**
     * Sanitizes a client-supplied {@link Pageable} against the given policy.
     *
     * @param pageable the incoming pageable; must not be {@code null}
     * @param policy   the endpoint pagination policy; must not be {@code null}
     * @return a new, safe {@link Pageable} with filtered sort, default sort
     *         applied when needed, and page size clamped to the policy maximum
     * @throws IllegalArgumentException if {@code pageable} or {@code policy} is {@code null}
     */
    public static Pageable sanitize(Pageable pageable, PagePolicy policy) {
        if (pageable == null) {
            throw new IllegalArgumentException("pageable must not be null");
        }
        if (policy == null) {
            throw new IllegalArgumentException("policy must not be null");
        }

        List<Sort.Order> orders = pageable.getSort().stream()
                .filter(order -> policy.sortable().contains(order.getProperty()))
                .toList();

        Sort sort = orders.isEmpty() ? policy.defaultSort() : Sort.by(orders);

        return PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), policy.maxPageSize()),
                sort
        );
    }

    /**
     * Pagination policy for a single endpoint.
     *
     * <p>Declares which properties the client is allowed to sort by, the sort
     * to apply when the client does not provide a valid one, and the maximum
     * page size accepted by the endpoint.</p>
     *
     * @param sortable    whitelist of allowed sort properties; must not be {@code null}
     * @param defaultSort sort applied when no requested property survives the whitelist;
     *                    must not be {@code null}
     * @param maxPageSize maximum allowed page size; must be positive
     */
    public record PagePolicy(
            Set<String> sortable,
            Sort defaultSort,
            int maxPageSize
    ) {

        /**
         * Validates the policy invariants.
         *
         * @throws IllegalArgumentException if any field is invalid
         */
        public PagePolicy {
            if (sortable == null || sortable.isEmpty()) {
                throw new IllegalArgumentException("sortable must not be null or empty");
            }
            if (defaultSort == null) {
                throw new IllegalArgumentException("defaultSort must not be null");
            }
            if (maxPageSize <= 0) {
                throw new IllegalArgumentException("maxPageSize must be positive");
            }
        }
    }
}