package com.artelier.api.catalog.repository;

import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.util.SearchTerms;
import org.springframework.data.jpa.domain.Specification;

/**
 * Specifications for filtering {@link Category} queries using JPA Criteria.
 */
public final class CategorySpecs {

    private CategorySpecs() {
    }

    /**
     * Filters categories whose name or slug matches the query, ignoring case
     * and accents.
     *
     * @param query raw search term from the client
     * @return a matching specification, or a conjunction if the query is blank
     */
    public static Specification<Category> nameContains(String query) {
        return (root, cq, cb) -> {
            String pattern = SearchTerms.toLikePattern(query);
            if (pattern == null) {
                return cb.conjunction();
            }
            return cb.or(
                    cb.like(SearchTerms.normalized(cb, root.get("name")), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, root.get("slug")), pattern, SearchTerms.ESCAPE));
        };
    }
}
