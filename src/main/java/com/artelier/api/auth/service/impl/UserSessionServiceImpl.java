package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.entity.UserSession;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.model.IssuedSession;
import com.artelier.api.auth.repository.UserSessionRepository;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.auth.util.RefreshTokenHasher;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.util.OpaqueRefreshTokenGenerator;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Implementation of {@link UserSessionService} responsible for managing user sessions,
 * issuing credentials, secure token rotation, and threat detection mechanisms such as
 * token reuse and compromise mitigation.
 *
 * <p>The refresh-token lifetime is sourced from {@link JwtProperties}.</p>
 */
@RequiredArgsConstructor
@Service
@Transactional
public class UserSessionServiceImpl implements UserSessionService {

    private final UserSessionRepository userSessionRepository;
    private final RefreshTokenHasher refreshTokenHasher;
    private final JwtProperties jwt;

    /**
     * {@inheritDoc}
     *
     * @throws ArtelierException if the provided user is null
     */
    @Override
    public IssuedSession create(User user) {
        if (user == null) {
            throw ArtelierException.badRequest("User cannot be null");
        }

        return createUserSession(user);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Configured with {@code noRollbackFor = ArtelierException.class} to ensure audit records
     * or security flags can be preserved even when unauthorized exceptions occur during rotation.</p>
     */
    @Override
    @Transactional(noRollbackFor = ArtelierException.class)
    public IssuedSession rotate(String refreshToken) {
        return rotateUserSession(refreshToken);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Revokes the target session and triggers a cascade global revocation across all active user sessions
     * if the revocation reason represents a security threat.</p>
     */
    @Override
    public void revoke(String refreshToken, SessionRevocationReason reason) {
        UserSession userSession = getUserSession(refreshToken);

        userSession.revoke(reason);
        userSessionRepository.save(userSession);

        if (reason != SessionRevocationReason.USER_LOGOUT
                && reason != SessionRevocationReason.SESSION_EXPIRED) {
            userSessionRepository.revokeAllByUserId(
                    userSession.getUser().getId(), Instant.now(), reason);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isActive(UUID sessionId, UUID userId) {
        if (sessionId == null || userId == null) {
            throw ArtelierException.badRequest("Invalid session or user ID");
        }

        return userSessionRepository.findById(sessionId)
                .filter(session -> session.getUser().getId().equals(userId))
                .map(UserSession::isValid)
                .orElse(false);
    }

    // --------------------------------------------------
    // Private methods
    // --------------------------------------------------

    /**
     * Retrieves a user session using the secure hash of its refresh token.
     *
     * @param refreshToken raw refresh token presented by the client
     * @return the persistent session associated with the provided refresh token
     * @throws ArtelierException if the token is null or no matching session exists
     */
    private UserSession getUserSession(String refreshToken) {
        if (refreshToken == null) {
            throw ArtelierException.badRequest("Refresh token cannot be null");
        }

        String refreshTokenHash = refreshTokenHasher.hash(refreshToken);

        return userSessionRepository.findByRefreshTokenHash(refreshTokenHash)
                .orElseThrow(() -> ArtelierException.unauthorized(
                        "No session found for the provided refresh token"
                ));
    }

    /**
     * Creates a new user session with a generated UUID and an associated refresh token.
     *
     * <p>Only the cryptographic hash of the refresh token is persisted in the database.</p>
     *
     * @param user the user who owns the new session
     * @return an {@link IssuedSession} containing the persisted entity and the raw token
     */
    private IssuedSession createUserSession(User user) {
        UUID sessionId = UUID.randomUUID();

        String refreshToken = OpaqueRefreshTokenGenerator.generate();

        String refreshTokenHash = refreshTokenHasher.hash(refreshToken);
        Instant now = Instant.now();

        UserSession userSession = UserSession.builder()
                .id(sessionId)
                .user(user)
                .refreshTokenHash(refreshTokenHash)
                .createdAt(now)
                .lastUsedAt(now)
                .expiresAt(now.plus(jwt.getRefreshExpirationDays(), ChronoUnit.DAYS))
                .build();

        userSessionRepository.save(userSession);

        return new IssuedSession(userSession, refreshToken);
    }

    /**
     * Rotates the refresh token associated with an existing user session.
     *
     * <p>The token is first looked up as the CURRENT hash of a session, so a normal
     * rotation never touches the previous-hash lookup. Only when no session holds it
     * as current is it checked against the previous hashes: a match means an already
     * consumed token is being replayed, which revokes every session of its owner.</p>
     *
     * @param currentRefreshToken raw refresh token to be rotated
     * @return an {@link IssuedSession} containing the updated session and the new raw token
     * @throws ArtelierException if the token is invalid, expired, revoked, or previously consumed
     */
    private IssuedSession rotateUserSession(String currentRefreshToken) {
        if (currentRefreshToken == null || currentRefreshToken.isBlank()) {
            throw ArtelierException.badRequest("Refresh token cannot be null or blank");
        }

        Instant now = Instant.now();
        String currentRefreshTokenHash = refreshTokenHasher.hash(currentRefreshToken);

        UserSession userSession = userSessionRepository
                .findByRefreshTokenHash(currentRefreshTokenHash)
                .orElseThrow(() -> {
                    revokeAllSessionsIfTokenReused(currentRefreshTokenHash);
                    return ArtelierException.unauthorized(
                            "No session found for the provided refresh token");
                });

        User user = userSession.getUser();

        if (user.isActive() ||
                user.getStatus() == UserStatus.PENDING_VERIFICATION ||
                user.getStatus() == UserStatus.SUSPENDED) {
            throw ArtelierException.unauthorized("User is not active");
        }

        if (userSession.isRevoked()) {
            int revokedSessions = userSessionRepository.revokeAllByUserId(
                    user.getId(), now,
                    SessionRevocationReason.SECURITY_ACTION);

            String message = revokedSessions == 1
                    ? "Session already revoked; 1 session was revoked."
                    : String.format("Session already revoked; %d sessions were revoked.", revokedSessions);

            throw ArtelierException.unauthorized(message);
        }

        if (userSession.getExpiresAt().isBefore(now)) {
            revoke(currentRefreshToken, SessionRevocationReason.SESSION_EXPIRED);
            throw ArtelierException.unauthorized("Session expired");
        }

        String newRefreshToken = OpaqueRefreshTokenGenerator.generate();
        String newRefreshTokenHash = refreshTokenHasher.hash(newRefreshToken);

        int updatedRows = userSessionRepository.rotateRefreshTokenHash(
                currentRefreshTokenHash,
                newRefreshTokenHash,
                now
        );

        if (updatedRows == 0) {
            throw ArtelierException.unauthorized(
                    "Refresh token already consumed"
            );
        }

        if (updatedRows > 1) {
            throw ArtelierException.internalServerError(
                    "Refresh token hash matched multiple active sessions"
            );
        }

        return new IssuedSession(userSession, newRefreshToken);
    }

    /**
     * Detects token reuse attempts by checking if a presented token matches a previously
     * rotated hash. If matched, it triggers a global revocation for the user as a security safeguard.
     *
     * @param refreshTokenHash the hash of the suspicious refresh token
     * @throws ArtelierException with an unauthorized status if reuse is detected
     */
    private void revokeAllSessionsIfTokenReused(String refreshTokenHash) {
        userSessionRepository.findByPreviousRefreshTokenHash(refreshTokenHash)
                .ifPresent(session -> {
                    int revokedSessions = userSessionRepository.revokeAllByUserId(
                            session.getUser().getId(),
                            Instant.now(),
                            SessionRevocationReason.SECURITY_ACTION
                    );

                    String message = revokedSessions == 1
                            ? "Refresh token compromised; 1 session was revoked."
                            : String.format("Refresh token compromised; %d sessions were revoked.", revokedSessions);

                    throw ArtelierException.unauthorized(message);
                });
    }
}