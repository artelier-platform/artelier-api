package com.artelier.api.shared.rls;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.Query;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class RlsTransactionManagerTest {

    private EntityManagerFactory emf;
    private EntityManager em;
    private EntityTransaction tx;
    private Query query;
    private TestableRlsTransactionManager manager;

    /**
     * Subclase de prueba que expone {@code doGetTransaction()} (protected) para poder
     * obtener un {@code JpaTransactionObject} real y pasarlo a {@code doBegin}.
     */
    static class TestableRlsTransactionManager extends RlsTransactionManager {
        TestableRlsTransactionManager(EntityManagerFactory emf) {
            super(emf);
        }

        Object getTransactionObject() {
            return doGetTransaction();
        }
    }

    @BeforeEach
    void setUp() {
        emf = mock(EntityManagerFactory.class);
        em = mock(EntityManager.class);
        tx = mock(EntityTransaction.class);
        query = mock(Query.class);

        when(em.getTransaction()).thenReturn(tx);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(new Object());

        manager = new TestableRlsTransactionManager(emf);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TransactionSynchronizationManager.clear();
    }

    private void bindHolder() {
        EntityManagerHolder holder = new EntityManagerHolder(em);
        TransactionSynchronizationManager.bindResource(emf, holder);
    }

    @Test
    void doBegin_withSystemContext_setsSystemRole() {
        bindHolder();
        Object txObject = manager.getTransactionObject();
        DbContext.runAsSystem(() -> manager.doBegin(txObject, TransactionDefinition.withDefaults()));

        verify(query).setParameter("userId", "");
        verify(query).setParameter("role", "SYSTEM");
        verify(query).getSingleResult();
    }

    @Test
    void doBegin_withAuthenticatedUserPrincipal_setsUserIdAndRole() {
        bindHolder();

        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getRole()).thenReturn(Role.ADMIN);

        UserPrincipal principal = mock(UserPrincipal.class);
        when(principal.getUser()).thenReturn(user);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null));

        Object txObject = manager.getTransactionObject();
        manager.doBegin(txObject, TransactionDefinition.withDefaults());

        verify(query).setParameter("userId", user.getId().toString());
        verify(query).setParameter("role", "ADMIN");
    }

    @Test
    void doBegin_withoutAuthentication_setsEmptyStrings() {
        bindHolder();
        SecurityContextHolder.clearContext();

        Object txObject = manager.getTransactionObject();
        manager.doBegin(txObject, TransactionDefinition.withDefaults());

        verify(query).setParameter("userId", "");
        verify(query).setParameter("role", "");
    }

    @Test
    void doBegin_withNonUserPrincipal_setsEmptyStrings() {
        bindHolder();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("anonymous", null));

        Object txObject = manager.getTransactionObject();
        manager.doBegin(txObject, TransactionDefinition.withDefaults());

        verify(query).setParameter("userId", "");
        verify(query).setParameter("role", "");
    }
}