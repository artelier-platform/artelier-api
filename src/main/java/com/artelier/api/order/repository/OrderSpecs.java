package com.artelier.api.order.repository;

import com.artelier.api.catalog.util.SearchTerms;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.enums.OrderStatus;
import jakarta.persistence.criteria.Expression;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;

/**
 * Specifications for filtering {@link Order} queries using JPA Criteria.
 */
public final class OrderSpecs {

    private OrderSpecs() {
    }

    /**
     * Filters orders whose customer name, customer email, contact phone or
     * tracking guide matches the query, ignoring case and accents.
     *
     * @param query raw search term from the client
     * @return a matching specification, or a conjunction if the query is blank
     */
    public static Specification<Order> matches(String query) {
        return (root, cq, cb) -> {
            String pattern = SearchTerms.toLikePattern(query);
            if (pattern == null) {
                return cb.conjunction();
            }

            Expression<String> fullName = cb.concat(
                    cb.concat(root.get("user").<String>get("firstName"), " "),
                    root.get("user").<String>get("lastName"));

            return cb.or(
                    cb.like(SearchTerms.normalized(cb, fullName), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, root.get("customerEmail")), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, root.get("contactPhone")), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, root.get("user").get("phoneNumber")), pattern,
                            SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, root.get("trackingGuide")), pattern, SearchTerms.ESCAPE));
        };
    }

    /**
     * Filters orders by status.
     *
     * @param status target status; may be {@code null}
     * @return a matching specification, or a conjunction if {@code status} is {@code null}
     */
    public static Specification<Order> hasStatus(OrderStatus status) {
        return (root, cq, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
    }

    /**
     * Filters orders created at or after the given instant.
     *
     * @param from inclusive lower bound; may be {@code null}
     * @return a matching specification, or a conjunction if {@code from} is {@code null}
     */
    public static Specification<Order> createdFrom(Instant from) {
        return (root, cq, cb) -> from == null
                ? cb.conjunction()
                : cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from);
    }

    /**
     * Filters orders created before the given instant.
     *
     * @param until exclusive upper bound; may be {@code null}
     * @return a matching specification, or a conjunction if {@code until} is {@code null}
     */
    public static Specification<Order> createdBefore(Instant until) {
        return (root, cq, cb) -> until == null
                ? cb.conjunction()
                : cb.lessThan(root.<Instant>get("createdAt"), until);
    }
}
