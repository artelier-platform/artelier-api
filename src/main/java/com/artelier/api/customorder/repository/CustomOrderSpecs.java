package com.artelier.api.customorder.repository;

import com.artelier.api.catalog.util.SearchTerms;
import com.artelier.api.customorder.entity.CustomOrder;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.user.entity.UserEmail;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.util.UUID;

public final class CustomOrderSpecs {

    private CustomOrderSpecs() {
    }

    public static Specification<CustomOrder> hasStatus(CustomOrderStatus status) {
        return (root, cq, cb) -> status == null
                ? cb.conjunction()
                : cb.equal(root.get("status"), status);
    }

    /** Matches the description or the customer's full name, username or email, ignoring accents. */
    public static Specification<CustomOrder> matches(String term) {
        return (root, cq, cb) -> {
            String pattern = SearchTerms.toLikePattern(term);
            if (pattern == null) {
                return cb.conjunction();
            }
            var user = root.get("user");
            Expression<String> fullName = cb.concat(
                    cb.concat(user.<String>get("firstName"), " "),
                    user.<String>get("lastName"));

            Subquery<UUID> byEmail = cq.subquery(UUID.class);
            Root<UserEmail> email = byEmail.from(UserEmail.class);
            byEmail.select(email.get("id")).where(
                    cb.equal(email.get("user"), user),
                    cb.like(SearchTerms.normalized(cb, email.get("email")), pattern, SearchTerms.ESCAPE));

            return cb.or(
                    cb.like(SearchTerms.normalized(cb, root.get("description")), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, fullName), pattern, SearchTerms.ESCAPE),
                    cb.like(SearchTerms.normalized(cb, user.get("username")), pattern, SearchTerms.ESCAPE),
                    cb.exists(byEmail));
        };
    }
}
