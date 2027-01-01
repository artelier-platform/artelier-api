package com.artelier.api.catalog.repository;

import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.util.SearchTerms;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.UUID;

/**
 * Specifications for filtering and ordering {@link Product} queries using JPA Criteria.
 */
public final class ProductSpecs {

    private ProductSpecs() {
    }

    /**
     * Filters products whose name or slug matches the search query in a
     * case-insensitive and accent-insensitive manner.
     *
     * @param query raw search term from the client
     * @return a specification matching name or slug, or a conjunction if blank
     */
    public static Specification<Product> nameContains(String query) {
        return (root, cq, cb) -> {
            String pattern = SearchTerms.toLikePattern(query);
            if (pattern == null) {
                return cb.conjunction();
            }

            Predicate byName = cb.like(
                    SearchTerms.normalized(cb, root.get("name")),
                    pattern,
                    SearchTerms.ESCAPE
            );

            Predicate bySlug = cb.like(
                    SearchTerms.normalized(cb, root.get("slug")),
                    pattern,
                    SearchTerms.ESCAPE
            );

            return cb.or(byName, bySlug);
        };
    }

    /**
     * Orders products by match relevance against the normalized name (exact match,
     * prefix match, then substring match), with deterministic tie-breakers.
     *
     * @param term raw search term used to compute relevance rank
     * @return a specification applying relevance ordering on non-count queries
     */
    public static Specification<Product> orderByRelevance(String term) {
        return (root, cq, cb) -> {
            String pattern = SearchTerms.toLikePattern(term);
            if (pattern == null || cq.getResultType() == Long.class || cq.getResultType() == long.class) {
                return cb.conjunction();
            }

            Expression<String> name = SearchTerms.normalized(cb, root.get("name"));
            String exact = pattern.substring(1, pattern.length() - 1);

            Expression<Integer> rank = cb.<Integer>selectCase()
                    .when(cb.like(name, exact, SearchTerms.ESCAPE), 0)
                    .when(cb.like(name, exact + "%", SearchTerms.ESCAPE), 1)
                    .otherwise(2);

            cq.orderBy(cb.asc(rank), cb.desc(root.get("createdAt")), cb.asc(root.get("id")));
            return cb.conjunction();
        };
    }

    /**
     * Filters products to only those currently marked as active.
     *
     * @return a specification matching active products
     */
    public static Specification<Product> isActive() {
        return (root, cq, cb) -> cb.isTrue(root.get("isActive"));
    }

    /**
     * Filters products by visibility.
     *
     * @param active {@code true} for active products, {@code false} for inactive
     *               ones; may be {@code null}
     * @return a specification matching the state, or a conjunction if {@code active} is {@code null}
     */
    public static Specification<Product> hasActive(Boolean active) {
        return (root, cq, cb) -> active == null
                ? cb.conjunction()
                : cb.equal(root.get("isActive"), active);
    }

    /**
     * Filters products belonging to the given category identifier.
     *
     * @param categoryId identifier of the target category; may be {@code null}
     * @return a specification matching the category, or a conjunction if {@code categoryId} is {@code null}
     */
    public static Specification<Product> hasCategory(UUID categoryId) {
        return (root, cq, cb) -> categoryId == null
                ? cb.conjunction()
                : cb.equal(root.get("category").get("id"), categoryId);
    }
}