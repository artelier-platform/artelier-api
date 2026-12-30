package com.artelier.api.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagerFactory;
import org.springframework.security.authorization.DefaultAuthorizationManagerFactory;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * Configures Spring Security role hierarchy and authorization manager beans so
 * elevated roles inherit lower-privilege authorities across request and method checks.
 */
@Configuration
public class RoleHierarchyConfig {

    /**
     * Defines the role hierarchy where {@code ROLE_OWNER} implicitly grants
     * all authorities assigned to {@code ROLE_ADMIN}.
     *
     * @return the configured {@link RoleHierarchy}
     */
    @Bean
    public RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.fromHierarchy(
                "ROLE_OWNER > ROLE_ADMIN"
        );
    }

    /**
     * Creates a request authorization manager enforcing {@code ROLE_ADMIN} while
     * respecting the configured {@link RoleHierarchy}.
     *
     * @param roleHierarchy hierarchy used to expand granted authorities
     * @return authorization manager for admin request matchers
     */
    @Bean
    public AuthorizationManager<RequestAuthorizationContext> adminAuthorizationManager(
            RoleHierarchy roleHierarchy
    ) {
        AuthorityAuthorizationManager<RequestAuthorizationContext> manager =
                AuthorityAuthorizationManager.hasRole("ADMIN");

        manager.setRoleHierarchy(roleHierarchy);

        return manager;
    }

    /**
     * Creates a generic authorization manager factory wired with the application's
     * {@link RoleHierarchy}. Declared {@code static} so Spring can instantiate it
     * early without eagerly initializing non-static configuration dependencies.
     *
     * @param roleHierarchy hierarchy used by produced authorization managers
     * @param <T>           authorization context type
     * @return configured {@link AuthorizationManagerFactory}
     */
    @Bean
    static <T> AuthorizationManagerFactory<T> authorizationManagerFactory(
            RoleHierarchy roleHierarchy
    ) {
        DefaultAuthorizationManagerFactory<T> factory = new DefaultAuthorizationManagerFactory<>();

        factory.setRoleHierarchy(roleHierarchy);

        return factory;
    }
}