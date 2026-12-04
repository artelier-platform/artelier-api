package com.artelier.api.user.service.impl;

import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.InvalidPaginationException;
import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.mapper.UserMapper;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.UserService;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

/**
 * Default implementation of {@link UserService}.
 *
 * <p>Exposes administrative and self-service operations over {@link com.artelier.api.user.entity.User}
 * accounts: lifecycle transitions ({@link #suspend(UUID)}, {@link #activate(UUID)}),
 * paginated listing, and profile retrieval/update.</p>
 *
 * <p><strong>Status:</strong> skeleton. All methods currently throw
 * {@link UnsupportedOperationException} and must be implemented. The Javadoc below
 * defines the contract each implementation is expected to honor.</p>
 *
 * <p>Expected cross-cutting behavior once implemented:</p>
 * <ul>
 *   <li>Methods that load a user by {@code userId} throw
 *       {@link com.artelier.api.user.exception.UserNotFoundException} when no user
 *       exists with that identifier.</li>
 *   <li>Mutating methods ({@link #suspend(UUID)}, {@link #activate(UUID)},
 *       {@link #updateProfile(UUID, UpdateUserProfileRequest)}) are expected to be
 *       transactional and idempotent where the operation is naturally idempotent
 *       (e.g. suspending an already-suspended user).</li>
 *   <li>Profile projections never expose credentials, tokens, or other sensitive
 *       material; mapping is delegated to {@link UserMapper}.</li>
 * </ul>
 *
 * @see UserService
 * @see com.artelier.api.user.entity.User
 * @see UserMapper
 */
@AllArgsConstructor
@Service
public class UserServiceImpl implements UserService {

    /**
     * Repository used to load, persist, and page over {@code User} aggregates.
     */
    private final UserRepository userRepository;

    /**
     * Mapper converting {@code User} entities to {@link UserProfileResponse} DTOs.
     */
    private final UserMapper userMapper;


    /**
     * Suspends the account identified by {@code userId}.
     *
     * <p>Suspension is a reversible administrative action: the account is blocked
     * from authenticating or acting on the platform until {@link #activate(UUID)}
     * is called. No data is deleted. The operation is expected to be idempotent
     * (suspending an already-suspended user must not fail) and transactional.</p>
     *
     * @param userId the identifier of the user to suspend; must not be {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     */
    @Transactional
    @Override
    public void suspend(UUID userId) {
        requireNonNull(userId, "userId");
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);
    }

    /**
     * Activates the account identified by {@code userId}.
     *
     * <p>Administrative counterpart to {@link #suspend(UUID)}: lifts a suspension.
     * This is <em>not</em> the email-driven activation performed by
     * {@code AccountVerificationService#activateIfEligible(UUID)}; here the caller
     * is an operator. Expected to be idempotent (activating an already-active user
     * must not fail) and transactional.</p>
     *
     * @param userId the identifier of the user to activate; must not be {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     */
    @Override
    public void activate(UUID userId) {
        requireNonNull(userId, "userId");
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);
    }

    /**
     * Returns a paginated list of user profiles.
     *
     * <p>Pagination is zero-based, matching Spring Data's {@link Page} contract.
     * The returned {@link Page} is never {@code null}; an out-of-range {@code page}
     * yields an empty page rather than an exception. A default sort (e.g. by
     * creation date) may be applied when the caller provides none.</p>
     *
     * @param page the zero-based page index; must be {@code >= 0}
     * @param size the page size; must be {@code > 0}
     * @return a non-null page of user profiles, possibly empty
     */
    @Override
    public Page<UserProfileResponse> listUsers(int page, int size) {
        if (page < 0 || size <= 0 || size > 100) {
            throw new InvalidPaginationException(page, size);
        }

        return userRepository.findAll(PageRequest.of(page, size)).map(userMapper::toProfileResponse);
    }

    /**
     * Returns the profile of the user identified by {@code userId}.
     *
     * <p>The response is a read-only projection produced by {@link UserMapper};
     * it does not expose credentials, tokens, or other sensitive material.</p>
     *
     * @param userId the identifier of the user whose profile is requested; must
     *               not be {@code null}
     * @return the user's profile; never {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     */
    @Override
    public UserProfileResponse getProfile(UUID userId) {
        requireNonNull(userId, "userId");
        return userRepository.findById(userId)
                .map(userMapper::toProfileResponse)
                .orElseThrow(() -> new UserNotFoundException(userId));
    }

    /**
     * Applies a partial update to the profile of the user identified by
     * {@code userId} and returns the resulting profile.
     *
     * <p>Partial semantics: only fields present in {@code request} are applied;
     * absent fields are left unchanged. Field-level validation (format, length)
     * is expected to have been performed by the web layer via the DTO; this method
     * should still enforce cross-field and business invariants (e.g. uniqueness of
     * a display name). Expected to be transactional: either all provided fields
     * are persisted or none are.</p>
     *
     * @param userId  the identifier of the user to update; must not be {@code null}
     * @param request the partial update payload; must not be {@code null}
     * @return the user's profile after the update; never {@code null}
     * @throws com.artelier.api.user.exception.UserNotFoundException if no user
     *         exists with the given {@code userId}
     */
     @Transactional
     @Override
     public UserProfileResponse updateProfile(UUID userId, UpdateUserProfileRequest request) {
     requireNonNull(userId, "userId");
     requireNonNull(request, "UpdateUserProfileRequest");

     User user = userRepository.findById(userId)
     .orElseThrow(() -> new UserNotFoundException(userId));

     if (user.getStatus() == UserStatus.SUSPENDED) throw new UserSuspendedException(userId);

     user.setFirstName(request.firstName() != null ? request.firstName() : user.getFirstName());
     user.setLastName(request.lastName() != null ? request.lastName() : user.getLastName());
     user.setProfileImageUrl(request.profileImageUrl() != null
     ? request.profileImageUrl() : user.getProfileImageUrl());

     userRepository.save(user);
     return userMapper.toProfileResponse(user);
     }
}