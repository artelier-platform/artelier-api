package com.artelier.api.shared.security;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PrincipalUtilsTest {

    private static UserPrincipal principalWith(UUID userId, String... roles) {
        UserPrincipal p = mock(UserPrincipal.class);
        User u = mock(User.class);
        when(u.getId()).thenReturn(userId);
        when(p.getUser()).thenReturn(u);
        // getAuthorities() returns Collection<? extends GrantedAuthority>: thenReturn(...) cannot
        // accept a List<GrantedAuthority> because of the wildcard capture, doReturn(...) can.
        doReturn(AuthorityUtils.createAuthorityList(roles)).when(p).getAuthorities();
        return p;
    }

    @Test
    @DisplayName("requireUserId throws 401 when principal is null")
    @SuppressWarnings("DataFlowIssue") // intentional: null is the case under test
    void requireUserId_null_throws401() {
        assertThatThrownBy(() -> PrincipalUtils.requireUserId(null))
                .isInstanceOf(ArtelierException.class);
    }

    @Test
    @DisplayName("requireUserId throws 401 when principal has no user")
    void requireUserId_nullUser_throws401() {
        UserPrincipal p = mock(UserPrincipal.class);
        when(p.getUser()).thenReturn(null);
        assertThatThrownBy(() -> PrincipalUtils.requireUserId(p))
                .isInstanceOf(ArtelierException.class);
    }

    @Test
    @DisplayName("requireUserId returns the user id")
    void requireUserId_ok_returnsId() {
        UUID id = UUID.randomUUID();
        UserPrincipal p = principalWith(id);
        UUID result = PrincipalUtils.requireUserId(p);
        assertThat(result).isEqualTo(id);
    }

    @Test
    @DisplayName("isOwner returns true when ids match")
    void isOwner_true() {
        UUID id = UUID.randomUUID();
        assertThat(PrincipalUtils.isOwner(principalWith(id), id)).isTrue();
    }

    @Test
    @DisplayName("isOwner returns false when ids differ")
    void isOwner_false() {
        assertThat(PrincipalUtils.isOwner(principalWith(UUID.randomUUID()), UUID.randomUUID()))
                .isFalse();
    }

    @Test
    @DisplayName("isOwner throws when principal is null")
    void isOwner_nullPrincipal_throws() {
        UUID ownerId = UUID.randomUUID(); // created outside the lambda: it must contain a single call
        assertThatThrownBy(() -> PrincipalUtils.isOwner(null, ownerId))
                .isInstanceOf(ArtelierException.class);
    }

    @Test
    @DisplayName("isAdmin returns false when principal is null")
    void falseWhenPrincipalNull() {
        assertThat(PrincipalUtils.isAdmin(null)).isFalse();
    }

    @Test
    @DisplayName("isAdmin returns false when authorities are empty")
    void falseWhenAuthoritiesEmpty() {
        UserPrincipal principal = mock(UserPrincipal.class);
        doReturn(List.of()).when(principal).getAuthorities();
        assertThat(PrincipalUtils.isAdmin(principal)).isFalse();
    }

    @Test
    @DisplayName("isAdmin returns true for ROLE_ADMIN")
    void isAdmin_true() {
        assertThat(PrincipalUtils.isAdmin(principalWith(UUID.randomUUID(), "ROLE_ADMIN"))).isTrue();
    }

    @Test
    @DisplayName("isAdmin returns false for non-admin roles")
    void isAdmin_false() {
        assertThat(PrincipalUtils.isAdmin(principalWith(UUID.randomUUID(), "ROLE_USER"))).isFalse();
    }
}