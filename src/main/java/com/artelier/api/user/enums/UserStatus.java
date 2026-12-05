package com.artelier.api.user.enums;

/**
 * Enumeration representing the lifecycle status of a user account within the Artelier application.
 *
 * <p>The status is a coarse-grained state machine. Legal transitions are:</p>
 * <pre>
 *   (registration) ──▶ PENDING_VERIFICATION ──(email verified)──▶ ACTIVE
 *                              │                                    │
 *                              │                                    │
 *                              └──────────(admin)───▶ SUSPENDED ◀───┘
 *                                                        │
 *                                                        └──(admin)──▶ ACTIVE
 * </pre>
 *
 * <ul>
 *   <li>{@link #PENDING_VERIFICATION} is the initial state of a self-registered
 *       account. It transitions to {@link #ACTIVE} when at least one email address
 *       is verified (see
 *       {@code AccountVerificationService#activateIfEligible(java.util.UUID)}).</li>
 *   <li>{@link #ACTIVE} is the normal operating state. It may transition to
 *       {@link #SUSPENDED} via an administrative action
 *       ({@code UserService#suspend(java.util.UUID)}).</li>
 *   <li>{@link #SUSPENDED} is a reversible administrative hold. It transitions
 *       back to {@link #ACTIVE} via
 *       {@code UserService#activate(java.util.UUID)}. Data is retained; nothing
 *       is deleted.</li>
 * </ul>
 *
 * <p>Status is persisted and referenced by authorization and verification flows,
 * so <strong>renaming or removing a constant is a breaking change</strong> for
 * existing data. Add new constants instead of repurposing existing ones.</p>
 *
 * @see com.artelier.api.user.entity.User
 * @see com.artelier.api.user.service.UserService
 */
public enum UserStatus {

    /**
     * Account has been created but is pending email address verification.
     *
     * <p>Initial state of a self-registered account. In this state the user cannot
     * authenticate or access protected features. The account is promoted to
     * {@link #ACTIVE} automatically once the eligibility rule is satisfied (at
     * least one verified email), as evaluated by
     * {@code AccountVerificationService#activateIfEligible(java.util.UUID)}.</p>
     */
    PENDING_VERIFICATION,

    /**
     * Account is fully verified, active, and authorized to access system features.
     *
     * <p>Normal operating state. May be moved to {@link #SUSPENDED} by an
     * administrative action; may be re-entered from {@link #SUSPENDED} when the
     * suspension is lifted.</p>
     */
    ACTIVE,

    /**
     * Account has been suspended due to policy violations, administrative action, or security concerns.
     *
     * <p>A reversible administrative hold: the account cannot authenticate or act
     * on the platform, but the user record and associated data are retained. It is
     * lifted by an administrative action that returns the account to
     * {@link #ACTIVE}.</p>
     */
    SUSPENDED
}