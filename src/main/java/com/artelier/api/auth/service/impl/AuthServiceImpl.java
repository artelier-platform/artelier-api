package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.exception.InvalidCredentialsException;
import com.artelier.api.auth.exception.RateLimitExceededException;
import com.artelier.api.auth.model.IssuedSession;
import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.auth.service.LoginAttemptService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.auth.util.RefreshTokenHasher;
import com.artelier.api.shared.util.StringNormalizer;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.exception.UsernameAlreadyTakenException;
import com.artelier.api.user.mapper.UserMapper;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.UserEmailService;
import lombok.AllArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * {@link AuthService} implementation handling user authentication, registration, token
 * refresh, and logout.
 */
@AllArgsConstructor
@Service
public class AuthServiceImpl implements AuthService {

    /**
     * Repository for querying and persisting {@link User} entities.
     */
    private final UserRepository userRepository;

    /**
     * Repository for user email records.
     */
    private final UserEmailRepository userEmailRepository;

    /**
     * Service for resolving verified email owners and registering user emails.
     */
    private final UserEmailService userEmailService;

    /**
     * Service managing session creation, rotation, and revocation.
     */
    private final UserSessionService userSessionService;

    /**
     * Service generating JWT access tokens and providing access token expiration settings.
     */
    private final UserJwtService userJwtService;

    /**
     * Encoder used to hash and verify user passwords.
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * Service enforcing login rate limits and resetting attempt counters on success.
     */
    private final LoginAttemptService loginAttemptService;

    /**
     * Mapper converting {@link User} entities into {@link UserProfileResponse} DTOs.
     */
    private final UserMapper userMapper;

    /**
     * Utility for hashing refresh tokens.
     */
    private final RefreshTokenHasher refreshTokenHasher;

    /**
     * Authenticates a user by normalized email or username identifier and password, enforces
     * login attempt limits, issues a new session and access token, and returns authentication
     * details.
     *
     * @param loginRequest login payload containing the user identifier and raw password
     * @return {@link AuthResponse} containing the access token, refresh token, expiration time,
     *         and user profile
     * @throws RateLimitExceededException   if login attempts for {@code identifier} are exceeded
     * @throws InvalidCredentialsException  if no matching user is found or the password does not match
     * @throws UserSuspendedException       if the resolved user account is suspended
     */
    @Override
    public AuthResponse login(LoginRequest loginRequest) {
        String identifier = StringNormalizer.normalizeLowerTrim(loginRequest.identifier());
        String password = loginRequest.password();

        if (!loginAttemptService.tryConsume(identifier)) {
            throw new RateLimitExceededException();
        }

        User user = resolveUser(identifier)
                .orElseThrow(InvalidCredentialsException::new);

        UUID userId = user.getId();

        passwordMatch(user, password);

        if (user.getStatus() == UserStatus.SUSPENDED) throw new UserSuspendedException(userId);

        loginAttemptService.reset(identifier);

        IssuedSession session = userSessionService.create(user);
        UserProfileResponse userProfileResponse = userMapper.toProfileResponse(user);

        return AuthResponse.of(
                userJwtService.generateAccessToken(userId, session.session().getId(), user.getRole()),
                session.refreshToken(),
                userJwtService.getAccessExpirationMs(),
                userProfileResponse
        );
    }

    /**
     * Registers a new {@link User} with {@link Role#BUYER} and {@link UserStatus#PENDING_VERIFICATION},
     * associates the provided email address, and returns the created user profile.
     *
     * @param registerRequest registration payload containing username, password, name, phone,
     *                        and email details
     * @return {@link UserProfileResponse} for the newly registered user
     * @throws UsernameAlreadyTakenException if the username already exists or violates a unique
     *                                       constraint upon persistence
     */
    @Override
    @Transactional
    public UserProfileResponse register(RegisterRequest registerRequest) {

        if (userRepository.existsByUsernameIgnoreCase(registerRequest.username())) {
            throw new UsernameAlreadyTakenException(registerRequest.username());
        }

        User user = User.builder()
                .username(registerRequest.username())
                .passwordHash(passwordEncoder.encode(registerRequest.password()))
                .firstName(registerRequest.firstName())
                .lastName(registerRequest.lastName())
                .phoneCountryCode(registerRequest.phoneCountryCode())
                .phoneNumber(registerRequest.phoneNumber())
                .role(Role.BUYER)
                .status(UserStatus.PENDING_VERIFICATION)
                .build();

        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new UsernameAlreadyTakenException(registerRequest.username());
        }

        userEmailService.addEmail(
                saved.getId(),
                registerRequest.email()
        );

        return userMapper.toProfileResponse(saved);
    }

    /**
     * Rotates the provided refresh token to issue a new session and access token for an active user.
     *
     * @param refreshToken current refresh token value
     * @return {@link AuthResponse} containing the new access token, rotated refresh token,
     *         expiration time, and user profile
     * @throws UserSuspendedException if the session owner's account is suspended
     */
    @Override
    public AuthResponse refresh(String refreshToken) {
        IssuedSession session = userSessionService.rotate(refreshToken);
        User user = session.session().getUser();

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new UserSuspendedException(user.getId());
        }

        return AuthResponse.of(
                userJwtService.generateAccessToken(user.getId(), session.session().getId(), session.session().getUser().getRole()),
                session.refreshToken(),
                userJwtService.getAccessExpirationMs(),
                userMapper.toProfileResponse(session.session().getUser())
        );
    }

    /**
     * Revokes the session associated with {@code refreshToken} due to user logout.
     *
     * @param refreshToken refresh token identifying the session to revoke
     */
    @Override
    public void logout(String refreshToken) {
        userSessionService.revoke(refreshToken, SessionRevocationReason.USER_LOGOUT);
    }

    /**
     * Verifies {@code password} against the user's stored password hash.
     *
     * @param user     target {@link User}
     * @param password raw password to validate
     * @throws InvalidCredentialsException if the password does not match
     */
    private void passwordMatch(User user, String password) {
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
    }

    /**
     * Resolves a {@link User} by verified email address (if {@code identifier} contains {@code '@'})
     * or by case-insensitive username.
     *
     * @param identifier normalized email address or username
     * @return matching {@link User} wrapped in an {@link Optional}, or empty if not found
     */
    private Optional<User> resolveUser(String identifier) {
        if (identifier.contains("@")) {
            return userEmailService.findVerifiedOwner(identifier);
        }
        return userRepository.findByUsernameIgnoreCase(identifier);
    }
}