package com.artelier.api.user.repository;

import com.artelier.api.catalog.util.SearchTerms;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

/**
 * Specifications for filtering {@link User} queries using JPA Criteria.
 */
public final class UserSpecs {

    private UserSpecs() {
    }

    /**
     * Filters users whose username, full name or any email matches the query,
     * ignoring case and accents.
     *
     * @param query raw search term from the client
     * @return a matching specification, or a conjunction if the query is blank
     */
    public static Specification<User> matches(String query) {
        return (root, cq, cb) -> {
            String pattern = SearchTerms.toLikePattern(query);
            if (pattern == null) {
                return cb.conjunction();
            }

            Expression<String> fullName = cb.concat(
                    cb.concat(root.<String>get("firstName"), " "),
                    root.<String>get("lastName"));

            // EXISTS instead of a join: a user with several emails appears once
            Subquery<Integer> email = cq.subquery(Integer.class);
            Root<UserEmail> userEmail = email.from(UserEmail.class);
            email.select(cb.literal(1)).where(
                    cb.equal(userEmail.get("user"), root),
                    cb.like(SearchTerms.normalized(cb, userEmail.get("email")), pattern, SearchTerms.ESCAPE));

            return cb.or(
                    cb.like(SearchTerms.normalized(cb, root.get("username")), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, fullName), pattern, SearchTerms.ESCAPE),
                    cb.exists(email));
        };
    }

    /**
     * Filters users by role.
     *
     * @param role target role; may be {@code null}
     * @return a matching specification, or a conjunction if {@code role} is {@code null}
     */
    public static Specification<User> hasRole(Role role) {
        return (root, cq, cb) -> role == null ? cb.conjunction() : cb.equal(root.get("role"), role);
    }

    /**
     * Filters users by account status.
     *
     * @param status target status; may be {@code null}
     * @return a matching specification, or a conjunction if {@code status} is {@code null}
     */
    public static Specification<User> hasStatus(UserStatus status) {
        return (root, cq, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
    }
}
