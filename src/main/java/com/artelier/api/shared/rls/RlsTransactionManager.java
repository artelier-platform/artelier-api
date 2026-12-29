package com.artelier.api.shared.rls;

import com.artelier.api.auth.security.UserPrincipal;
import jakarta.persistence.EntityManagerFactory;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;

/**
 * Transaction manager extension that propagates the authenticated caller's
 * identity and role into PostgreSQL session variables when Row-Level Security
 * (RLS) is enabled via {@code app.rls.enabled=true}.
 *
 * <p>Uses transaction-scoped {@code set_config(..., true)} calls at transaction
 * start so pooled connections do not leak identity context across requests.</p>
 */
@Component("transactionManager")
@ConditionalOnProperty(name = "app.rls.enabled", havingValue = "true")
public class RlsTransactionManager extends JpaTransactionManager {

    /**
     * Creates a new RLS-aware transaction manager backed by the given JPA
     * {@link EntityManagerFactory}.
     *
     * @param entityManagerFactory JPA entity manager factory for the data source
     */
    public RlsTransactionManager(EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    /**
     * Begins the underlying JPA transaction and binds {@code app.user_id} and
     * {@code app.role} on the active PostgreSQL connection for the duration of
     * the transaction.
     *
     * @param transaction  transaction object being started
     * @param definition transaction attributes and isolation settings
     */
    @Override
    protected void doBegin(@NonNull Object transaction, @NonNull TransactionDefinition definition) {
        super.doBegin(transaction, definition);

        String userId = "";
        String role = "";
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (DbContext.isSystem()) {
            role = "SYSTEM";
        } else if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            userId = principal.getUser().getId().toString();
            role = principal.getUser().getRole().name();
        }

        EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager
                .getResource(Objects.requireNonNull(getEntityManagerFactory()));

        Objects.requireNonNull(holder).getEntityManager()
                .createNativeQuery("""
                        SELECT set_config('app.user_id', :userId, true),
                               set_config('app.role', :role, true)
                        """)
                .setParameter("userId", userId)
                .setParameter("role", role)
                .getSingleResult();
    }
}