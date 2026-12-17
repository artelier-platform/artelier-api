package com.artelier.api.shared.security;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.shared.exception.ArtelierException;

import java.util.Objects;
import java.util.UUID;

/**
 * Utility methods for working with the authenticated {@link UserPrincipal}.
 *
 * <p>Centralizes the authorization checks that are repeated across controllers
 * so that the "unauthenticated" contract (a {@code 401 Unauthorized} response)
 * and the role checks live in a single place.</p>
 *
 * <p>All methods are stateless and thread-safe.</p>
 *
 * @see UserPrincipal
 * @see ArtelierException#unauthorized(String)
 */
public final class PrincipalUtils {

    /** Name of the authority granted to administrators. */
    private static final String ROLE_ADMIN = "ROLE_ADMIN";

    private PrincipalUtils() {
        // Utility class — not instantiable.
    }

    /**
     * Returns the identifier of the authenticated user, or throws if there is
     * no authenticated user.
     *
     * <p>A missing principal or a principal without an attached user means the
     * request is not authenticated, so this method fails with a
     * {@code 401 Unauthorized} error.</p>
     *
     * @param principal the authenticated principal, may be {@code null}
     * @return the identifier of the authenticated user, never {@code null}
     * @throws ArtelierException with {@code 401 Unauthorized} status when the
     *         principal is {@code null} or has no associated user
     */
    public static UUID requireUserId(UserPrincipal principal) {
        if (principal == null || principal.getUser() == null) {
            throw ArtelierException.unauthorized("Authentication required");
        }
        return principal.getUser().getId();
    }

    /**
     * Checks whether the authenticated user owns the resource identified by
     * {@code userId}.
     *
     * <p>Ownership is defined as equality between the resource owner's
     * identifier and the authenticated user's identifier. The principal must
     * be present; a missing principal is treated as unauthenticated and fails
     * with a {@code 401 Unauthorized} error.</p>
     *
     * @param principal the authenticated principal, may be {@code null}
     * @param userId    the identifier of the resource owner, may be {@code null}
     * @return {@code true} if the authenticated user is the owner of the
     *         resource, {@code false} otherwise
     * @throws ArtelierException with {@code 401 Unauthorized} status when the
     *         principal is {@code null} or has no associated user
     */
    public static boolean isOwner(UserPrincipal principal, UUID userId) {
        return Objects.equals(requireUserId(principal), userId);
    }

    /**
     * Checks whether the authenticated user has the administrator role.
     *
     * <p>A {@code null} principal is not an administrator; this method never
     * throws for that case.</p>
     *
     * @param principal the authenticated principal, may be {@code null}
     * @return {@code true} if the principal carries the {@code ROLE_ADMIN}
     *         authority, {@code false} otherwise
     */
    public static boolean isAdmin(UserPrincipal principal) {
        if (principal == null) return false;
        return principal.getAuthorities().stream()
                .anyMatch(authority -> Objects.equals(authority.getAuthority(), ROLE_ADMIN));
    }
}