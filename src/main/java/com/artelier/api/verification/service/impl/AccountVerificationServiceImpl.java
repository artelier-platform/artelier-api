package com.artelier.api.verification.service.impl;

import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.verification.service.AccountVerificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Default implementation of {@link AccountVerificationService}.
 *
 * <p>Coordinates the transition of a user from {@link UserStatus#PENDING_VERIFICATION}
 * to {@link UserStatus#ACTIVE} based on the verification state of their email
 * addresses. This service acts as the single authoritative point for promoting a
 * pending account, so that callers (e.g. the email verification flow) do not
 * duplicate the eligibility rules.</p>
 *
 * <p>The eligibility rule is intentionally conservative and idempotent:</p>
 * <ul>
 *   <li>A user is eligible for activation only if they currently have
 *       {@link UserStatus#PENDING_VERIFICATION}.</li>
 *   <li>At least one of the user's email addresses must be verified
 *       ({@link UserEmail#isVerified()}).</li>
 *   <li>If the user is already {@link UserStatus#ACTIVE} (or in any other
 *       non-pending state), no state change is performed. This makes the
 *       operation safe to invoke multiple times, for example on repeated
 *       verification callbacks.</li>
 * </ul>
 *
 * <p>This implementation performs a read-modify-write on the {@link User} entity
 * and delegates persistence to {@link UserRepository#save(Object)}. It does not
 * manage transactions itself; callers are expected to invoke it within an active
 * transaction so that the status update and any surrounding workflow (such as
 * marking the email as verified) commit atomically.</p>
 *
 * @see AccountVerificationService
 * @see UserStatus
 * @see UserEmail#isVerified()
 */
@Service
@RequiredArgsConstructor
public class AccountVerificationServiceImpl
        implements AccountVerificationService {

    /**
     * Repository used to load and persist {@link User} aggregates.
     */
    private final UserRepository userRepository;

    /**
     * Repository used to inspect the verification state of the user's email
     * addresses.
     */
    private final UserEmailRepository userEmailRepository;

    /**
     * Activates the user identified by {@code userId} if, and only if, they are
     * currently pending verification, have at least one verified email and have a
     * verified phone.
     *
     * <p>The method is idempotent: invoking it on an already-active user, or on
     * a pending user without any verified email, leaves the persisted state
     * untouched and simply returns the current status. This makes it safe to
     * call from retry-prone flows (e.g. webhook or polling-based verification
     * callbacks).</p>
     *
     * <p>When activation occurs, the user's status is set to
     * {@link UserStatus#ACTIVE} and the entity is persisted via
     * {@link UserRepository#save(Object)}. The returned status always reflects
     * the <em>post-operation</em> state, regardless of whether a change was
     * made.</p>
     *
     * @param userId the identifier of the user to evaluate; must not be
     *               {@code null}
     * @return the user's status after the eligibility check and any resulting
     *         activation; never {@code null}
     * @throws UserNotFoundException if no user exists with the given
     *                               {@code userId}
     * @throws IllegalArgumentException if {@code userId} is {@code null}
     *                                  (propagated from the repository layer)
     */
    @Override
    public UserStatus activateIfEligible(UUID userId) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        boolean hasVerifiedEmail =
                userEmailRepository.findByUserId(userId)
                        .stream()
                        .anyMatch(UserEmail::isVerified);

        boolean hasVerifiedPhone = user.getPhoneVerifiedAt() != null;

        if (hasVerifiedEmail
                && hasVerifiedPhone
                && user.getStatus() == UserStatus.PENDING_VERIFICATION) {

            user.setStatus(UserStatus.ACTIVE);

            userRepository.save(user);
        }

        return user.getStatus();
    }
}