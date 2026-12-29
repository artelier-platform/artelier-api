package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.entity.UserSession;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.mapper.UserSessionMapper;
import com.artelier.api.auth.model.IssuedSession;
import com.artelier.api.auth.repository.UserSessionRepository;
import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.auth.util.RefreshTokenHasher;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.security.OpaqueRefreshTokenGenerator;
import com.artelier.api.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Implementation of {@link UserSessionService} responsible for managing user
 * sessions, issuing credentials, secure token rotation, and threat detection
 * mechanisms such as token reuse and compromise mitigation.
 *
 * <p>The refresh-token lifetime is sourced from {@link JwtProperties}, and
 * session cache evictions via {@link SessionCacheService} are deferred until
 * after transaction commit to prevent stale cache re-population by concurrent
 * requests.</p>
 */
@RequiredArgsConstructor
@Service
@Transactional
public class UserSessionServiceImpl implements UserSessionService {

    private final UserSessionRepository userSessionRepository;
    private final RefreshTokenHasher refreshTokenHasher;
    private final JwtProperties jwt;
    private final UserSessionMapper userSessionMapper;
    private final SessionCacheService sessionCacheService;

    /**
     * {@inheritDoc}
     *
     * @throws ArtelierException if {@code user} is {@code null}
     */
    @Override
    public IssuedSession create(User user) {
        if (user == null) {
            throw ArtelierException.badRequest("User cannot be null");
        }

        String refreshToken = OpaqueRefreshTokenGenerator.generate();
        String refreshTokenHash = refreshTokenHasher.hash(refreshToken);
        Instant now = Instant.now();

        UserSession userSession = userSessionMapper.toEntity(
                user,
                refreshTokenHash,
                now.plus(jwt.getRefreshExpirationDays(), ChronoUnit.DAYS)
        );

        UserSession saved = userSessionRepository.save(userSession);

        return new IssuedSession(saved, refreshToken);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Configured with {@code noRollbackFor = ArtelierException.class} so
     * security flags, revocation state, or post-commit cache evictions are
     * preserved when unauthorized exceptions occur during rotation.</p>
     */
    @Override
    @Transactional(noRollbackFor = ArtelierException.class)
    public IssuedSession rotate(String refreshToken) {
        return rotateUserSession(refreshToken);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Revokes the session matching {@code refreshToken}, schedules cache
     * eviction after commit, and cascades a global revocation across all      * the user's sessions when {@code reason} is neither
     * {@link SessionRevocationReason#USER_LOGOUT} nor
     * {@link SessionRevocationReason#SESSION_EXPIRED}.</p>
     *
     * @throws ArtelierException if {@code refreshToken} is {@code null} or no
     *                           matching session exists
     */
    @Override
    public void revoke(String refreshToken, SessionRevocationReason reason) {
        if (refreshToken == null) {
            throw ArtelierException.badRequest("Refresh token cannot be null");
        }

        String refreshTokenHash = refreshTokenHasher.hash(refreshToken);

        UserSession userSession = userSessionRepository.findByRefreshTokenHash(refreshTokenHash)
                .orElseThrow(() -> ArtelierException.unauthorized(
                        "No session found for the provided refresh token"
                ));

        userSession.revoke(reason);
        userSessionRepository.save(userSession);
        evictAfterCommit(List.of(userSession.getId()));

        if (reason != SessionRevocationReason.USER_LOGOUT
                && reason != SessionRevocationReason.SESSION_EXPIRED) {
            revokeAll(userSession.getUser().getId(), reason);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Captures the affected session IDs before bulk revocation so every
     * corresponding entry can be evicted from {@link SessionCacheService} after
     * the transaction commits.</p>
     */
    @Override
    public int revokeAll(UUID userId, SessionRevocationReason reason) {
        // Read the ids first so every affected cache entry can be evicted
        List<UUID> sessionIds = userSessionRepository.findIdsByUserId(userId);
        int revokedSessions = userSessionRepository.revokeAllByUserId(userId, Instant.now(), reason);
        evictAfterCommit(sessionIds);
        return revokedSessions;
    }

    /**
     * {@inheritDoc}
     *
     * @throws ArtelierException if {@code sessionId} or {@code userId} is
     *                           {@code null}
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
     * Rotates the refresh token associated with an existing user session.
     *
     * <p>Looks up {@code currentRefreshToken} as the current hash first so
     * normal rotations avoid querying previous hashes. Only when no current
     * match exists is the previous-hash lookup performed to detect replay of a
     * consumed token and revoke all sessions for that user. On successful
     * rotation, cache eviction is scheduled for after commit.</p>
     *
     * @param currentRefreshToken raw refresh token to be rotated
     * @return an {@link IssuedSession} containing the updated session and the
     *         new raw token
     * @throws ArtelierException if the token is blank/null, unknown, expired,
     *                           already revoked, already consumed, or belongs to
     *                           a non-active user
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

        if (!user.isActive() || user.isPendingVerification() || user.isSuspended()) {
            throw ArtelierException.unauthorized("User is not active");
        }

        if (userSession.isRevoked()) {
            int revokedSessions = revokeAll(user.getId(), SessionRevocationReason.SECURITY_ACTION);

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

        evictAfterCommit(List.of(userSession.getId()));

        return new IssuedSession(userSession, newRefreshToken);
    }

    /**
     * Checks whether {@code refreshTokenHash} matches a previously rotated
     * refresh token and, if so, revokes all sessions for that user as a
     * compromise safeguard.
     *
     * @param refreshTokenHash hash of the presented refresh token
     * @throws ArtelierException with unauthorized status if token reuse is
     *                           detected
     */
    private void revokeAllSessionsIfTokenReused(String refreshTokenHash) {
        userSessionRepository.findByPreviousRefreshTokenHash(refreshTokenHash)
                .ifPresent(session -> {
                    int revokedSessions = revokeAll(
                            session.getUser().getId(),
                            SessionRevocationReason.SECURITY_ACTION
                    );

                    String message = revokedSessions == 1
                            ? "Refresh token compromised; 1 session was revoked."
                            : String.format("Refresh token compromised; %d sessions were revoked.", revokedSessions);

                    throw ArtelierException.unauthorized(message);
                });
    }

    /**
     * Schedules {@link SessionCacheService#evict(UUID)} for each ID in
     * {@code sessionIds} after the current transaction commits, avoiding a race
     * where a concurrent request re-caches pre-revocation state. If no
     * transaction synchronization is active (for example, in unit tests),
     * eviction runs immediately.
     *
     * @param sessionIds identifiers of sessions to evict from the cache
     */
    private void evictAfterCommit(List<UUID> sessionIds) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            // No transaction (e.g. plain unit tests): evict right away
            sessionIds.forEach(sessionCacheService::evict);
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sessionIds.forEach(sessionCacheService::evict);
            }
        });
    }
}