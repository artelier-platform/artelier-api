package com.artelier.api.user.service;

import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.dto.response.UserProfileResponse;
import org.springframework.data.domain.Page;

import java.util.UUID;

/**
 * Application service exposing user account lifecycle and profile operations.
 *
 * <p>This interface is the public boundary for user-facing use cases. Implementations
 * are expected to enforce authorization, transaction boundaries, and domain rules
 * (e.g. which status transitions are legal), and to translate domain exceptions into
 * the application's {@code ArtelierException} hierarchy so that the web layer can
 * dispatch them uniformly.</p>
 *
 * <p>Identifiers are {@link UUID}s. Methods that take a {@code userId} and return
 * a {@link UserProfileResponse} are expected to throw
 * {@code com.artelier.api.user.exception.UserNotFoundException} when no user exists
 * with that identifier; this is documented per method rather than globally so that
 * each contract is explicit.</p>
 *
 * @see com.artelier.api.user.dto.response.UserProfileResponse
 * @see UpdateUserProfileRequest
 */
public interface UserService {

    /**
     * Suspends the account identified by {@code userId}.
     *
     * <p>Suspension is a reversible administrative action: the account is prevented
     * from authenticating or acting on the platform until it is reactivated via
     * {@link #activate(UUID)}. The user record is retained; no data is deleted.</p>
     *
     * <p>Implementations should be idempotent: suspending an already-suspended user
     * must not fail and must leave the persisted state unchanged. The operation is
     * expected to be transactional.</p>
     *
     * @param userId the identifier of the user to suspend; must not be {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws IllegalArgumentException if {@code userId} is {@code null}
     */
    void suspend(UUID userId);

    /**
     * Activates the account identified by {@code userId}.
     *
     * <p>This is the administrative counterpart to {@link #suspend(UUID)} and is
     * distinct from the email-driven activation performed by
     * {@code AccountVerificationService#activateIfEligible(UUID)}: here the caller
     * is an operator lifting a suspension, not the verification flow promoting a
     * pending account.</p>
     *
     * <p>Implementations should be idempotent: activating an already-active user
     * must not fail and must leave the persisted state unchanged. The operation is
     * expected to be transactional.</p>
     *
     * @param userId the identifier of the user to activate; must not be {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws IllegalArgumentException if {@code userId} is {@code null}
     */
    void activate(UUID userId);

    /**
     * Returns a paginated list of user profiles, optionally searched and filtered.
     *
     * <p>Pagination is zero-based, matching Spring Data's {@link Page} contract.
     * The returned {@link Page} is never {@code null}; an out-of-range {@code page}
     * yields an empty page rather than an exception. Implementations may apply a
     * default sort (e.g. by creation date) when none is specified by the caller.</p>
     *
     * @param search text matched against username, full name or email; may be {@code null}
     * @param role   optional role filter; may be {@code null}
     * @param status optional status filter; may be {@code null}
     * @param page the zero-based page index; must be {@code >= 0}
     * @param size the page size; must be {@code > 0}
     * @return a non-null page of user profiles, possibly empty
     * @throws IllegalArgumentException if {@code page} is negative or {@code size}
     *         is not positive
     */
    Page<UserProfileResponse> listUsers(String search, Role role, UserStatus status, int page, int size);

    /**
     * Returns the profile of the user identified by {@code userId}.
     *
     * <p>The response is a read-only projection; it does not expose credentials,
     * tokens, or other sensitive material.</p>
     *
     * @param userId the identifier of the user whose profile is requested; must
     *               not be {@code null}
     * @return the user's profile; never {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws IllegalArgumentException if {@code userId} is {@code null}
     */
    UserProfileResponse getProfile(UUID userId);

    /**
     * Applies a partial update to the profile of the user identified by
     * {@code userId} and returns the resulting profile.
     *
     * <p>The update is partial in the sense that only the fields present in
     * {@code request} are considered; absent fields are left unchanged. Validation
     * of field-level constraints (format, length, etc.) is the responsibility of
     * the request DTO and is expected to have been performed by the web layer
     * before this method is invoked. Implementations should still enforce
     * cross-field and business invariants (e.g. uniqueness of a display name).</p>
     *
     * <p>The operation is expected to be transactional: either all provided fields
     * are persisted or none are.</p>
     *
     * @param userId  the identifier of the user to update; must not be {@code null}
     * @param request the partial update payload; must not be {@code null}
     * @return the user's profile after the update; never {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     * @throws IllegalArgumentException if {@code userId} or {@code request} is
     *         {@code null}, or if the request violates a business invariant
     */
    UserProfileResponse updateProfile(UUID userId, UpdateUserProfileRequest request);
}