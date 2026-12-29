package com.artelier.api.auth.service;

import com.artelier.api.auth.entity.UserSession;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.mapper.UserSessionMapper;
import com.artelier.api.auth.repository.UserSessionRepository;
import com.artelier.api.auth.service.impl.UserSessionServiceImpl;
import com.artelier.api.auth.util.RefreshTokenHasher;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserSessionService - reuse detection")
class UserSessionReuseDetectionTest {

    private static final String OLD_TOKEN = "old-refresh-token";
    private static final String OLD_HASH = "hash:" + OLD_TOKEN;

    @Mock private UserSessionRepository sessionRepository;
    @Mock private RefreshTokenHasher hasher;
    @Mock private UserSessionMapper userSessionMapper;
    @Mock private SessionCacheService sessionCacheService;

    private UserSessionServiceImpl service;

    private User user;

    @BeforeEach
    void setUp() {
        JwtProperties jwt = new JwtProperties();
        jwt.setRefreshExpirationDays(7);
        service = new UserSessionServiceImpl(sessionRepository, hasher, jwt,
                userSessionMapper, sessionCacheService);

        lenient().when(hasher.hash(anyString()))
                .thenAnswer(inv -> "hash:" + inv.getArgument(0));

        // Simula lo que hace MapStruct + @PrePersist al crear una sesión.
        lenient().when(userSessionMapper.toEntity(any(User.class), anyString(), any(Instant.class)))
                .thenAnswer(invocation -> {
                    User u = invocation.getArgument(0);
                    String hash = invocation.getArgument(1);
                    Instant expiresAt = invocation.getArgument(2);
                    Instant now = Instant.now();
                    return UserSession.builder()
                            .id(UUID.randomUUID())
                            .user(u)
                            .refreshTokenHash(hash)
                            .createdAt(now)
                            .lastUsedAt(now)
                            .expiresAt(expiresAt)
                            .build();
                });

        user = User.builder()
                .id(UUID.randomUUID())
                .username("Geronimo01")
                .status(UserStatus.ACTIVE)
                .build();
    }

    private UserSession sessionWith(String currentHash, String previousHash,
                                    Instant revokedAt, SessionRevocationReason reason) {
        return UserSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .refreshTokenHash(currentHash)
                .previousRefreshTokenHash(previousHash)
                .expiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .revokedAt(revokedAt)
                .revocationReason(reason)
                .build();
    }

    private static void assertUnauthorized(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    @DisplayName("a token that was already rotated revokes ALL sessions of its owner with SECURITY_ACTION and fails with 401")
    void reuseRevokesAllSessions() {
        UserSession session = sessionWith("new-hash", OLD_HASH, null, null);
        when(sessionRepository.findByPreviousRefreshTokenHash(OLD_HASH))
                .thenReturn(Optional.of(session));

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository).revokeAllByUserId(
                eq(user.getId()),
                any(Instant.class),
                eq(SessionRevocationReason.SECURITY_ACTION));
    }

    @Test
    @DisplayName("a detected reuse never issues a new token nor rotates anything")
    void reuseNeverIssuesToken() {
        UserSession session = sessionWith("new-hash", OLD_HASH, null, null);
        when(sessionRepository.findByPreviousRefreshTokenHash(OLD_HASH))
                .thenReturn(Optional.of(session));

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository, never()).rotateRefreshTokenHash(any(), any(), any());
    }

    @Test
    @DisplayName("rotating the same token twice: the first works, the second fails and leaves the sessions revoked")
    void secondRotationFails() {
        UserSession session = sessionWith(OLD_HASH, null, null, null);
        // After the first rotation OLD_HASH is no longer the current hash of any session.
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH))
                .thenReturn(Optional.of(session))
                .thenReturn(Optional.empty());
        when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);
        when(sessionRepository.findByPreviousRefreshTokenHash(OLD_HASH))
                .thenReturn(Optional.of(sessionWith("new-hash", OLD_HASH, null, null)));

        var first = service.rotate(OLD_TOKEN);
        assertThat(first.refreshToken()).isNotEqualTo(OLD_TOKEN);

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository).revokeAllByUserId(
                eq(user.getId()),
                any(Instant.class),
                eq(SessionRevocationReason.SECURITY_ACTION));
    }

    @Test
    @DisplayName("an unknown token (not current, not previous) is a plain 401 and revokes nobody")
    void unknownTokenRevokesNobody() {
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.empty());
        when(sessionRepository.findByPreviousRefreshTokenHash(OLD_HASH)).thenReturn(Optional.empty());

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
    }

    @Test
    @DisplayName("the current token is never checked against the previous hash (no false positives on a normal rotation)")
    void noFalsePositiveOnNormalRotation() {
        UserSession session = sessionWith(OLD_HASH, "even-older-hash", null, null);
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));
        when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

        service.rotate(OLD_TOKEN);

        verify(sessionRepository, never()).findByPreviousRefreshTokenHash(OLD_HASH);
    }

    @Test
    @DisplayName("the new hash differs from the one being replaced, so the old one can be stored as previous")
    void newHashDiffersFromOld() {
        UserSession session = sessionWith(OLD_HASH, null, null, null);
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));
        when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

        service.rotate(OLD_TOKEN);

        verify(sessionRepository).rotateRefreshTokenHash(
                eq(OLD_HASH),
                org.mockito.ArgumentMatchers.argThat(newHash -> !newHash.equals(OLD_HASH)),
                any(Instant.class)
        );
    }

    @Test
    @DisplayName("lost race (0 rows updated) is 401 and does not mass-revoke by itself")
    void lostRaceDoesNotMassRevoke() {
        UserSession session = sessionWith(OLD_HASH, null, null, null);
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));
        when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(0);

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
    }

    @Test
    @DisplayName("a null refresh token is a 400, not a NullPointerException")
    void nullTokenIsBadRequest() {
        assertThatThrownBy(() -> service.rotate(null))
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("an expired session is actually marked as revoked with SESSION_EXPIRED, then 401")
    void expiredSessionIsMarked() {
        UserSession session = sessionWith(OLD_HASH, null, null, null);
        session.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        assertThat(session.getRevokedAt()).isNotNull();
        assertThat(session.getRevocationReason()).isEqualTo(SessionRevocationReason.SESSION_EXPIRED);
        verify(sessionRepository).save(session);
    }

    @Test
    @DisplayName("a revoked session presented again is treated as compromise: revokes ALL sessions of the owner with SECURITY_ACTION and fails with 401")
    void revokedSessionTreatedAsCompromise() {
        UserSession session = sessionWith(OLD_HASH, null,
                Instant.now().minus(1, ChronoUnit.HOURS), SessionRevocationReason.USER_LOGOUT);
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository).revokeAllByUserId(
                eq(user.getId()),
                any(Instant.class),
                eq(SessionRevocationReason.SECURITY_ACTION));
    }

    @Test
    @DisplayName("a session that is both revoked and expired still counts as compromise, expiry must not mask it")
    void revokedAndExpiredIsCompromise() {
        UserSession session = sessionWith(OLD_HASH, null,
                Instant.now().minus(1, ChronoUnit.HOURS), SessionRevocationReason.USER_LOGOUT);
        session.setExpiresAt(Instant.now().minus(2, ChronoUnit.HOURS));
        when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));

        assertUnauthorized(() -> service.rotate(OLD_TOKEN));

        verify(sessionRepository).revokeAllByUserId(
                eq(user.getId()),
                any(Instant.class),
                eq(SessionRevocationReason.SECURITY_ACTION));
    }
}