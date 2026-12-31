package com.artelier.api.config;

import com.artelier.api.auth.service.SessionCacheService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * Shared helpers to authenticate MockMvc requests as a given user, with a real
 * {@link UserPrincipal} so that {@code @AuthenticationPrincipal} resolves exactly
 * as in production. Used by the @WebMvcTest slices that run with {@link WithSecurity}.
 */
public final class TestAuth {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    private TestAuth() {
    }

    public static User user(UUID id, String username, Role role, UserStatus status) {
        return User.builder()
                .id(id).username(username).passwordHash("hash")
                .firstName("Geronimo").lastName("Rodriguez")
                .phoneCountryCode("+57").phoneNumber("3001234567")
                .role(role).status(status)
                .build();
    }

    public static RequestPostProcessor authenticatedAs(User user) {
        UserPrincipal principal = new UserPrincipal(user);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));
    }

    public static RequestPostProcessor buyer(UUID id) {
        return authenticatedAs(user(id, "buyer", Role.BUYER, UserStatus.ACTIVE));
    }

    public static RequestPostProcessor pendingBuyer(UUID id) {
        return authenticatedAs(user(id, "pending", Role.BUYER, UserStatus.PENDING_VERIFICATION));
    }

    public static RequestPostProcessor admin(UUID userId) {
        return authenticatedAs(
                user(userId, "admin", Role.ADMIN, UserStatus.ACTIVE)
        );
    }
}