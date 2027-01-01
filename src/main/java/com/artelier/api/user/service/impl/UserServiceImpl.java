package com.artelier.api.user.service.impl;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Pageable;
import com.artelier.api.user.repository.UserSpecs;
import com.artelier.api.user.enums.Role;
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
import lombok.AllArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

/**
 * Default implementation of {@link UserService}.
 *
 * <p>Exposes administrative and self-service operations over {@link User}
 * accounts: lifecycle transitions ({@link #suspend(UUID)}, {@link #activate(UUID)}),
 * paginated listing, and profile retrieval/update.</p>
 *
 * <p>Cross-cutting behavior:</p>
 * <ul>
 *   <li>Methods that load a user by {@code userId} reject {@code null} via
 *       {@code Arguments.requireNonNull} and throw {@link UserNotFoundException}
 *       when no user exists with that identifier.</li>
 *   <li>Mutating methods ({@link #suspend(UUID)}, {@link #activate(UUID)},
 *       {@link #updateProfile(UUID, UpdateUserProfileRequest)}) persist changes
 *       transactionaly and are idempotent where applicable.</li>
 *   <li>Profile projections never expose credentials, tokens, or other sensitive
 *       material; mapping is delegated to {@link UserMapper}.</li>
 * </ul>
 *
 * @see UserService
 * @see User
 * @see UserMapper
 */
@AllArgsConstructor
@Service
@Transactional
public class UserServiceImpl implements UserService {

    /**
     * Repository used to load, persist, and page over {@code User} aggregates.
     */
    private final UserRepository userRepository;

    /**
     * Mapper converting {@code User} entities to {@link UserProfileResponse} DTOs.
     */
    private final UserMapper userMapper;

    private static final String USER_ID_NOT_NULL_PARAMETER = "User ID";

    /**
     * {@inheritDoc}
     *
     * <p>Sets {@link UserStatus#SUSPENDED} and persists the user inside a
     * transaction.</p>
     *
     * @throws UserNotFoundException if no user exists with {@code userId}
     */
    @Transactional
    @Override
    public void suspend(UUID userId) {
        requireNonNull(userId, USER_ID_NOT_NULL_PARAMETER);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Sets {@link UserStatus#ACTIVE} and persists the user.</p>
     *
     * @throws UserNotFoundException if no user exists with {@code userId}
     */
    @Override
    public void activate(UUID userId) {
        requireNonNull(userId, USER_ID_NOT_NULL_PARAMETER);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Enforces a maximum page size of {@code 100} and throws
     * {@link InvalidPaginationException} for invalid bounds.</p>
     *
     * @throws InvalidPaginationException if {@code page} is less than 0,
     *         {@code size} is less than or equal to 0, or {@code size} is
     *         greater than 100
     */
    @Override
    @Transactional(readOnly = true)
    public Page<UserProfileResponse> listUsers(String search, Role role, UserStatus status, int page, int size) {
        if (page < 0 || size <= 0 || size > 100) {
            throw InvalidPaginationException.of(page, size);
        }

        Specification<User> spec = Specification
                .where(UserSpecs.matches(search))
                .and(UserSpecs.hasRole(role))
                .and(UserSpecs.hasStatus(status));
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        return userRepository.findAll(spec, pageable).map(userMapper::toProfileResponse);
    }

    /**
     * {@inheritDoc}
     *
     * @throws UserNotFoundException if no user exists with {@code userId}
     */
    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        requireNonNull(userId, USER_ID_NOT_NULL_PARAMETER);
        return userRepository.findById(userId)
                .map(userMapper::toProfileResponse)
                .orElseThrow(() -> UserNotFoundException.of(userId));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Rejects suspended accounts with {@link UserSuspendedException} and
     * applies only non-null fields from {@code request}.</p>
     *
     * @throws UserNotFoundException  if no user exists with {@code userId}
     * @throws UserSuspendedException if the user account is suspended
     */
    @Transactional
    @Override
    public UserProfileResponse updateProfile(UUID userId, UpdateUserProfileRequest request) {
        requireNonNull(userId, USER_ID_NOT_NULL_PARAMETER);
        String updateUserProfileRequestNullParameter = "Update User Profile Request";
        requireNonNull(request, updateUserProfileRequestNullParameter);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) throw UserSuspendedException.of(userId);

        user.setFirstName(request.firstName() != null ? request.firstName() : user.getFirstName());
        user.setLastName(request.lastName() != null ? request.lastName() : user.getLastName());
        user.setProfileImageUrl(request.profileImageUrl() != null
                ? request.profileImageUrl() : user.getProfileImageUrl());

        userRepository.save(user);
        return userMapper.toProfileResponse(user);
    }
}