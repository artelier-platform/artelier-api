package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.dto.request.ForgotPasswordRequest;
import com.artelier.api.auth.dto.request.GoogleLoginRequest;
import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.request.ResetPasswordRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.dto.response.PasswordRecoveryResponse;
import com.artelier.api.auth.entity.PasswordResetToken;
import com.artelier.api.auth.entity.UserIdentity;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.auth.exception.InvalidCredentialsException;
import com.artelier.api.auth.exception.RateLimitExceededException;
import com.artelier.api.auth.model.GoogleTokenClaims;
import com.artelier.api.auth.model.IssuedSession;
import com.artelier.api.auth.repository.PasswordResetTokenRepository;
import com.artelier.api.auth.repository.UserIdentityRepository;
import com.artelier.api.auth.security.GoogleIdTokenVerifier;
import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.auth.service.LoginAttemptService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.integration.mail.service.PasswordResetMailSender;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.util.StringNormalizer;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.exception.UsernameAlreadyTakenException;
import com.artelier.api.user.mapper.UserMapper;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.UserEmailService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

/**
 * {@link AuthService} implementation handling user authentication, registration, Google
 * sign-in, token refresh, logout, and password recovery flows.
 */
@RequiredArgsConstructor
@Service
@Transactional
public class AuthServiceImpl implements AuthService {

    private static final String PROVIDER_GOOGLE = "google";
    private static final int USERNAME_MAX_LENGTH = 40;
    private static final int FIRST_NAME_MAX_LENGTH = 58;
    private static final int LAST_NAME_MAX_LENGTH = 34;
    private static final int MAX_USERNAME_ATTEMPTS = 7;
    private static final SecureRandom USERNAME_SUFFIX_RANDOM = new SecureRandom();

    /**
     * Repository for querying and persisting {@link User} entities.
     */
    private final UserRepository userRepository;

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
     * Verifier validating Google ID tokens and extracting normalized claims.
     */
    private final GoogleIdTokenVerifier googleIdTokenVerifier;

    /**
     * Repository for querying and persisting external {@link UserIdentity} links.
     */
    private final UserIdentityRepository userIdentityRepository;

    /**
     * Repository for persisting, consuming, and invalidating password reset tokens.
     */
    private final PasswordResetTokenRepository passwordResetTokenRepository;

    /**
     * Mail sender used to dispatch password recovery emails.
     */
    private final PasswordResetMailSender passwordResetMailSender;

    // =========================
    // AUTH & SESSIONS
    // =========================

    /**
     * Authenticates a user by normalized email or username identifier and password, enforces
     * login attempt limits, issues a new session and access token, and returns authentication
     * details.
     *
     * @param loginRequest login payload containing the user identifier and raw password
     * @return {@link AuthResponse} containing the access token, refresh token, expiration time,
     *         and user profile
     * @throws RateLimitExceededException  if login attempts for {@code identifier} are exceeded
     * @throws InvalidCredentialsException if no matching user is found or the password does not match
     * @throws UserSuspendedException      if the resolved user account is suspended
     */
    @Transactional
    @Override
    public AuthResponse login(LoginRequest loginRequest) {
        String identifier = requireNonNull(
                StringNormalizer.normalizeLowerTrim(loginRequest.identifier()), "identifier");

        String password = requireNonNull(loginRequest.password(), "password");

        if (!loginAttemptService.tryConsume(identifier)) {
            throw RateLimitExceededException.exceeded();
        }

        User user = resolveUser(identifier)
                .orElseThrow(InvalidCredentialsException::invalid);

        passwordMatch(user, password);

        if (user.isSuspended()) {
            throw UserSuspendedException.of(user.getId());
        }

        loginAttemptService.reset(identifier);

        return issueSessionResponse(user);
    }

    /**
     * Authenticates a user via a Google ID token, resolving an existing external identity,
     * linking a verified email account, or provisioning a new {@code ACTIVE} {@code BUYER}
     * account before issuing a session.
     *
     * @param googleLoginRequest payload containing the raw Google ID token
     * @return {@link AuthResponse} containing the access token, refresh token, expiration time,
     *         and user profile
     * @throws UserSuspendedException if the resolved user account is suspended
     */
    @Override
    public AuthResponse loginWithGoogle(GoogleLoginRequest googleLoginRequest) {
        requireNonNull(googleLoginRequest, "googleLoginRequest");

        GoogleTokenClaims claims = googleIdTokenVerifier.verify(googleLoginRequest.idToken());
        String normalizedEmail = normalizeEmail(claims.email());

        User user = userIdentityRepository
                .findByProviderAndProviderSubject(PROVIDER_GOOGLE, claims.subject())
                .map(UserIdentity::getUser)
                .orElseGet(() -> linkOrCreateGoogleUser(claims, normalizedEmail));

        if (user.isSuspended()) {
            throw UserSuspendedException.of(user.getId());
        }

        return issueSessionResponse(user);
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
    public UserProfileResponse register(RegisterRequest registerRequest) {
        if (userRepository.existsByUsernameIgnoreCase(registerRequest.username())) {
            throw UsernameAlreadyTakenException.of(registerRequest.username());
        }

        User user = userMapper.toEntity(
                registerRequest,
                passwordEncoder.encode(registerRequest.password()),
                Role.BUYER,
                UserStatus.PENDING_VERIFICATION
        );

        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw UsernameAlreadyTakenException.of(registerRequest.username(), e);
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
    @Transactional
    @Override
    public AuthResponse refresh(String refreshToken) {
        IssuedSession session = userSessionService.rotate(refreshToken);
        User user = session.session().getUser();

        if (user.isSuspended()) {
            throw UserSuspendedException.of(user.getId());
        }

        return issueSessionResponseFromSession(user, session);
    }

    /**
     * Revokes the session associated with {@code refreshToken} due to user logout.
     *
     * @param refreshToken refresh token identifying the session to revoke
     */
    @Transactional
    @Override
    public void logout(String refreshToken) {
        userSessionService.revoke(refreshToken, SessionRevocationReason.USER_LOGOUT);
    }

    // =========================
    // PASSWORD RECOVERY
    // =========================

    /**
     * Initiates a password recovery flow using a generic response to avoid disclosing
     * whether an account exists.
     *
     * <p>If a verified, non-suspended owner exists for the requested email, a single-use
     * reset token is issued and emailed.
     *
     * @param request payload containing the target email address
     * @return generic {@link PasswordRecoveryResponse}
     */
    @Override
    @Transactional
    public PasswordRecoveryResponse forgotPassword(ForgotPasswordRequest request) {
        PasswordRecoveryResponse response = new PasswordRecoveryResponse(
                "If the account exists, a password recovery email will be sent."
        );

        String email = request.email();

        Optional<User> userOpt = userEmailService.findVerifiedOwner(email);

        if (userOpt.isEmpty()) {
            return response;
        }

        User user = userOpt.get();

        if (user.isSuspended() || user.getStatus() == UserStatus.PENDING_VERIFICATION) {
            return response;
        }

        issuePasswordReset(user, email);
        return response;
    }

    /**
     * Validates a password-reset token, consumes it atomically, updates the user's password
     * hash, invalidates pending reset tokens, and revokes all active sessions.
     *
     * @param request payload containing the reset token and new password
     * @return confirmation {@link PasswordRecoveryResponse}
     * @throws ArtelierException     if the token is invalid, expired, or already consumed
     * @throws UserNotFoundException if the token's subject user no longer exists
     * @throws UserSuspendedException if the user account is suspended
     */
    @Override
    @Transactional
    public PasswordRecoveryResponse resetPassword(ResetPasswordRequest request) {
        String token = request.token();

        if (!userJwtService.validateToken(token, TokenReason.PASSWORD_RESET)) {
            throw ArtelierException.unauthorized("Invalid or expired password-reset token.");
        }

        UUID userId = userJwtService.extractUserId(token);
        UUID tokenId = userJwtService.extractTokenId(token);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> UserNotFoundException.of(userId));

        if (user.isSuspended()) throw UserSuspendedException.of(userId);

        Instant now = Instant.now();

        int consumed = passwordResetTokenRepository.consumeIfValid(
                userId,
                tokenId,
                now
        );

        if (consumed != 1) throw ArtelierException.unauthorized("Invalid or expired password-reset token.");

        // Invalidate any other pending password-reset tokens.
        passwordResetTokenRepository.invalidatePendingTokens(userId, now);

        // Update the user's password.
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));

        // Revoke all active sessions after the password has changed.
        userSessionService.revokeAll(
                userId,
                SessionRevocationReason.PASSWORD_CHANGED
        );

        return new PasswordRecoveryResponse(
                "Your password has been changed successfully."
        );
    }

    // =========================
    // HELPERS
    // =========================

    /**
     * Generates and persists a password reset token for {@code user} and emails it to {@code email}.
     *
     * @param user  target user account
     * @param email verified email address where the token is sent
     */
    private void issuePasswordReset(User user, String email) {
        UUID userId = user.getId();
        Instant now = Instant.now();

        String token = userJwtService.generatePasswordResetToken(userId);
        UUID tokenId = userJwtService.extractTokenId(token);

        passwordResetTokenRepository.invalidatePendingTokens(userId, now);

        PasswordResetToken resetToken = PasswordResetToken.builder()
                .user(user)
                .tokenId(tokenId)
                .expiresAt(now.plusMillis(userJwtService.getPasswordResetExpirationMs()))
                .build();

        passwordResetTokenRepository.save(resetToken);

        passwordResetMailSender.sendPasswordReset(email, token);
    }

    /**
     * Links a verified Google identity to an existing account or provisions a new buyer user.
     *
     * @param claims          verified claims extracted from the Google ID token
     * @param normalizedEmail normalized email address from {@code claims}
     * @return existing or newly provisioned {@link User}
     */
    private User linkOrCreateGoogleUser(GoogleTokenClaims claims, String normalizedEmail) {
        if (!claims.emailVerified()) {
            throw ArtelierException.unauthorized("Google email is not verified");
        }

        Optional<User> verifiedOwner = userEmailService.findVerifiedOwner(normalizedEmail);
        if (verifiedOwner.isPresent()) {
            User existingUser = verifiedOwner.get();
            linkIdentity(existingUser, claims.subject());
            return existingUser;
        }

        if (userEmailService.existsByEmail(normalizedEmail)) {
            throw ArtelierException.conflict(
                    "An unverified account already uses this email. Verify your email before linking Google.");
        }

        User newUser = createGoogleUser(claims);
        userEmailService.addVerifiedPrimaryEmail(newUser.getId(), normalizedEmail);
        linkIdentity(newUser, claims.subject());
        return newUser;
    }

    /**
     * Creates a new {@link User} from Google claims, retrying candidate usernames on collisions.
     *
     * @param claims verified claims extracted from the Google ID token
     * @return persisted {@link User}
     */
    private User createGoogleUser(GoogleTokenClaims claims) {
        String firstName = resolveNamePart(claims.givenName(), claims.fullName(), "User", FIRST_NAME_MAX_LENGTH);
        String lastName = resolveNamePart(claims.familyName(), null, "Google", LAST_NAME_MAX_LENGTH);

        String lastCandidate = null;
        for (int attempt = 0; attempt < MAX_USERNAME_ATTEMPTS; attempt++) {
            String candidateUsername = buildCandidateUsername(claims, attempt);
            lastCandidate = candidateUsername;

            if (userRepository.existsByUsernameIgnoreCase(candidateUsername)) {
                continue;
            }

            User user = buildGoogleUserEntity(candidateUsername, firstName, lastName);

            try {
                return userRepository.saveAndFlush(user);
            } catch (DataIntegrityViolationException ex) {
                if (attempt == MAX_USERNAME_ATTEMPTS - 1) {
                    throw UsernameAlreadyTakenException.of(candidateUsername, ex);
                }
            }
        }

        String fallback = fallbackUsername(claims.subject());
        User fallbackUser = buildGoogleUserEntity(fallback, firstName, lastName);
        try {
            return userRepository.saveAndFlush(fallbackUser);
        } catch (DataIntegrityViolationException ex) {
            String conflictHandle = lastCandidate != null ? lastCandidate : fallback;
            throw UsernameAlreadyTakenException.of(conflictHandle, ex);
        }
    }

    /**
     * Builds an active {@link Role#BUYER} entity for Google-provisioned accounts.
     *
     * @param username  chosen username
     * @param firstName resolved given name
     * @param lastName  resolved family name
     * @return unsaved {@link User} instance
     */
    private User buildGoogleUserEntity(String username, String firstName, String lastName) {
        return User.builder()
                .username(username)
                .passwordHash(null)
                .firstName(firstName)
                .lastName(lastName)
                .phoneCountryCode(null)
                .phoneNumber(null)
                .role(Role.BUYER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    /**
     * Persists an external {@link UserIdentity} link for the given user and provider subject.
     *
     * @param user            target user account
     * @param providerSubject unique subject identifier from the identity provider
     */
    private void linkIdentity(User user, String providerSubject) {
        UserIdentity identity = UserIdentity.builder()
                .user(user)
                .provider(PROVIDER_GOOGLE)
                .providerSubject(providerSubject)
                .build();

        try {
            userIdentityRepository.saveAndFlush(identity);
        } catch (DataIntegrityViolationException ex) {
            throw ArtelierException.conflict("Google identity is already linked to an account");
        }
    }

    /**
     * Builds a candidate username from Google claims for the specified retry attempt.
     *
     * @param claims  Google token claims
     * @param attempt zero-based retry index
     * @return candidate username truncated to {@link #USERNAME_MAX_LENGTH}
     */
    private String buildCandidateUsername(GoogleTokenClaims claims, int attempt) {
        String nameLastName = sanitizeUsernameBase(
                joinNonBlank(claims.givenName(), claims.familyName())
        );
        if (nameLastName.isBlank()) {
            nameLastName = sanitizeUsernameBase(claims.fullName());
        }

        String usernameBase = sanitizeUsernameBase(claims.givenName());
        if (usernameBase.isBlank()) {
            usernameBase = nameLastName;
        }

        if (attempt == 0 && !nameLastName.isBlank()) {
            return truncate(nameLastName, USERNAME_MAX_LENGTH);
        }

        if (attempt == 1 && !usernameBase.isBlank()) {
            return truncate(usernameBase, USERNAME_MAX_LENGTH);
        }

        if (usernameBase.isBlank()) {
            return fallbackUsername(claims.subject());
        }

        String suffix = String.valueOf(100 + USERNAME_SUFFIX_RANDOM.nextInt(900));
        int maxBaseLen = Math.max(0, USERNAME_MAX_LENGTH - suffix.length());
        String candidate = truncate(usernameBase, maxBaseLen) + suffix;
        return truncate(candidate, USERNAME_MAX_LENGTH);
    }

    /**
     * Concatenates two optional strings if both are non-blank, or returns whichever is non-blank.
     *
     * @param first  first string
     * @param second second string
     * @return joined string, or empty string if both are blank
     */
    private String joinNonBlank(String first, String second) {
        String a = first == null ? "" : first.trim();
        String b = second == null ? "" : second.trim();
        if (a.isBlank()) {
            return b;
        }
        if (b.isBlank()) {
            return a;
        }
        return a + b;
    }

    /**
     * Generates a deterministic-prefix fallback username from the provider subject.
     *
     * @param subject provider subject identifier
     * @return sanitized fallback username
     */
    private String fallbackUsername(String subject) {
        String cleanSub = subject == null ? "" : subject.replaceAll("[^A-Za-z0-9]", "");
        String prefix = "u_";
        String subPart = truncate(cleanSub, USERNAME_MAX_LENGTH - prefix.length());
        return subPart.isBlank() ? "google_user" : prefix + subPart;
    }

    /**
     * Strips whitespace and disallows characters outside the permitted username ASCII ranges.
     *
     * @param raw raw candidate string
     * @return sanitized username base
     */
    private String sanitizeUsernameBase(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim()
                .replaceAll("\\s+", "")
                .replaceAll("[^\\x21-\\x3F\\x41-\\x7E]", "");
    }

    /**
     * Resolves a name segment using a primary value, secondary fallback, and default fallback.
     *
     * @param primary   preferred name candidate
     * @param secondary secondary candidate (first token of full name if used)
     * @param fallback  default value when no candidate is usable
     * @param maxLength maximum allowed length
     * @return resolved and truncated name segment
     */
    private String resolveNamePart(String primary, String secondary, String fallback, int maxLength) {
        String value = (primary != null && !primary.isBlank()) ? primary.trim() : "";
        if (value.isBlank() && secondary != null && !secondary.isBlank()) {
            value = secondary.trim().split("\\s+")[0];
        }
        if (value.isBlank()) {
            value = fallback;
        }
        return truncate(value, maxLength);
    }

    /**
     * Truncates {@code value} to {@code maxLength} characters when necessary.
     *
     * @param value     source string
     * @param maxLength maximum character count
     * @return truncated string, or {@code null} if {@code value} is {@code null}
     */
    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    /**
     * Validates and normalizes an email claim from Google.
     *
     * @param email raw email string
     * @return normalized lowercase trimmed email
     */
    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw ArtelierException.unauthorized("Google ID token missing email claim");
        }
        return requireNonNull(StringNormalizer.normalizeLowerTrim(email), "email");
    }

    /**
     * Creates a new session for {@code user} and builds the corresponding {@link AuthResponse}.
     *
     * @param user authenticated user
     * @return {@link AuthResponse} with access and refresh tokens
     */
    private AuthResponse issueSessionResponse(User user) {
        IssuedSession session = userSessionService.create(user);
        return issueSessionResponseFromSession(user, session);
    }

    /**
     * Builds an {@link AuthResponse} from an already created or rotated {@link IssuedSession}.
     *
     * @param user    authenticated user
     * @param session issued session containing the rotated refresh token
     * @return {@link AuthResponse} with access and refresh tokens
     */
    private AuthResponse issueSessionResponseFromSession(User user, IssuedSession session) {
        UserProfileResponse profile = userMapper.toProfileResponse(user);
        return AuthResponse.of(
                userJwtService.generateAccessToken(user.getId(), session.session().getId(), user.getRole()),
                session.refreshToken(),
                userJwtService.getAccessExpirationMs(),
                profile
        );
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
            throw InvalidCredentialsException.invalid();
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