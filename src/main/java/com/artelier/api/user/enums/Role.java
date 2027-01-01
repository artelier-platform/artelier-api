package com.artelier.api.user.enums;

/**
 * Authorization roles assignable to a {@code User}.
 *
 * <p>Roles are coarse-grained and mutually exclusive in practice: a user holds a
 * single role that determines the high-level capabilities they are granted by the
 * security layer (e.g. via Spring Security authorities derived from this enum).
 * Fine-grained permissions, if needed, should be modeled separately rather than by
 * expanding this enum.</p>
 *
 * <p>This enum is persisted and referenced by security configuration, so
 * <strong>renaming or removing a constant is a breaking change</strong> for existing
 * data and for any authority strings derived from {@link #name()}. Add new constants
 * instead of repurposing existing ones.</p>
 *
 * @see com.artelier.api.user.entity.User
 */
public enum Role {

    /**
     * Platform administrator.
     *
     * <p>Grants access to administrative operations such as suspending or activating
     * user accounts and listing all users (see
     * {@link com.artelier.api.user.service.UserService#suspend(java.util.UUID)},
     * {@link com.artelier.api.user.service.UserService#activate(java.util.UUID)},
     * {@link com.artelier.api.user.service.UserService#listUsers(String, Role, UserStatus, int, int)}).
     * This role is expected to be assigned out-of-band, not through self-service
     * registration.</p>
     */
    ADMIN,

    /**
     * Buyer.
     *
     * <p>Default role for regular customers of the Artelier platform. Grants access
     * to buyer-facing features (catalog browsing, orders, and management of the
     * user's own profile and email addresses). This is the role assigned to
     * self-registered accounts.</p>
     */
    BUYER,

    /**
     * Store or business owner.
     *
     * <p>Grants access to owner-scoped management capabilities within the Artelier
     * platform. Like {@link #ADMIN}, this role is assigned out-of-band rather than
     * via standard self-service buyer registration.</p>
     */
    OWNER
}