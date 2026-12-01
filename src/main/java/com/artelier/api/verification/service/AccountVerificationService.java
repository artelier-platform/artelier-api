package com.artelier.api.verification.service;

import com.artelier.api.user.enums.UserStatus;

import java.util.UUID;

/**
 * Service contract for managing user account verification and eligibility-based status transitions.
 *
 * <p>This service owns the <em>activation rule</em> that decides whether a user
 * account should be promoted from {@link UserStatus#PENDING_VERIFICATION} to
 * {@link UserStatus#ACTIVE}. Keeping the rule behind a single method ensures that
 * every activation path (email verification today, and any future verification
 * channel) evaluates the same predicate, avoiding divergent behaviors between
 * flows.</p>
 *
 * <p>Implementations are expected to be <strong>idempotent</strong>: evaluating
 * an already-active user, or a pending user that does not yet meet the criteria,
 * must not change the persisted state. This makes the method safe to invoke from
 * retry-prone callbacks (e.g. webhook or polling-based verification flows).</p>
 *
 * @see UserStatus
 * @see com.artelier.api.user.service.UserService
 */
public interface AccountVerificationService {

    /**
     * Evaluates whether a user account meets the criteria for activation (e.g., verified email)
     * and transitions its status if eligible.
     *
     * <p>The eligibility rule is intentionally conservative:</p>
     * <ul>
     *   <li>Only accounts currently in {@link UserStatus#PENDING_VERIFICATION}
     *       are considered. Accounts in {@link UserStatus#ACTIVE} or
     *       {@link UserStatus#SUSPENDED} are left untouched.</li>
     *   <li>At least one verified email address must belong to the account
     *       (verified phone, if supported, is evaluated by the implementation
     *       according to the same predicate).</li>
     * </ul>
     *
     * <p>The method is idempotent: calling it on an already-active user, or on a
     * pending user that does not yet satisfy the criteria, leaves the persisted
     * state unchanged and simply returns the current status.</p>
     *
     * <p>The returned value always reflects the <em>post-operation</em> state,
     * whether a change was made.</p>
     *
     * @param userId the unique identifier of the user account to evaluate; must
     *               not be {@code null}
     * @return the updated {@link UserStatus} of the account after processing;
     *         never {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws IllegalArgumentException if {@code userId} is {@code null}
     */
    UserStatus activateIfEligible(UUID userId);
}