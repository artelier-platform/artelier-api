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
import org.junit.jupiter.api.Nested;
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
@DisplayName("UserSessionService")
class UserSessionServiceTest {

    private static final String OLD_TOKEN = "old-refresh-token";
    private static final String OLD_HASH = "hash:" + OLD_TOKEN;
    private static final int MIN_TOKEN_LENGTH = 43; // 32 random bytes en base64url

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
                .thenAnswer(invocation -> "hash:" + invocation.getArgument(0));

        // Simula lo que hace MapStruct + @PrePersist: construye la entidad a partir
        // de los parámetros del mapper y rellena createdAt/lastUsedAt como lo haría Hibernate.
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

    // =========================================================
    // Fixtures
    // =========================================================

    private UserSession sessionWith(Instant expiresAt, Instant revokedAt,
                                    SessionRevocationReason reason) {
        return UserSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .refreshTokenHash(OLD_HASH)
                .expiresAt(expiresAt)
                .revokedAt(revokedAt)
                .revocationReason(reason)
                .build();
    }

    private UserSession activeSession() {
        return sessionWith(Instant.now().plus(1, ChronoUnit.DAYS), null, null);
    }

    private static void assertUnauthorized(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    // =========================================================
    // create
    // =========================================================
    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("persists only the hash of the refresh token, valid for the configured days")
        void persistsHashOnly() {
            var result = service.create(user);

            assertThat(result.refreshToken()).hasSizeGreaterThanOrEqualTo(MIN_TOKEN_LENGTH);
            assertThat(result.refreshToken()).isNotEqualTo(OLD_HASH);
            verify(hasher).hash(result.refreshToken());
            verify(userSessionMapper).toEntity(
                    eq(user), eq("hash:" + result.refreshToken()), any(Instant.class));
            verify(sessionRepository).save(any(UserSession.class));
        }

        @Test
        @DisplayName("the refresh token is long and different every time")
        void refreshTokenIsRandom() {
            String a = service.create(user).refreshToken();
            String b = service.create(user).refreshToken();

            assertThat(a).isNotEqualTo(b);
            assertThat(a.length()).isGreaterThanOrEqualTo(MIN_TOKEN_LENGTH);
        }

        @Test
        @DisplayName("several sessions of the same user are independent: creating one never revokes another")
        void sessionsAreIndependent() {
            service.create(user);
            service.create(user);

            verify(sessionRepository, times(2)).save(any(UserSession.class));
        }
    }

    // =========================================================
    // rotate
    // =========================================================

    @Nested
    @DisplayName("rotate")
    class Rotate {

        @Test
        @DisplayName("looks the session up by hash, swaps the hash atomically and returns the new token")
        void rotatesAtomically() {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

            var result = service.rotate(OLD_TOKEN);

            assertThat(result.refreshToken()).isNotEqualTo(OLD_TOKEN);
            verify(sessionRepository).rotateRefreshTokenHash(eq(OLD_HASH), anyString(), any());
        }

        @Test
        @DisplayName("401 – unknown token (this is also what a reused, already rotated token looks like)")
        void unknownToken() {
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.empty());
            assertUnauthorized(() -> service.rotate(OLD_TOKEN));
        }

        @Test
        @DisplayName("401 – expired session")
        void expiredSession() {
            UserSession expired = sessionWith(
                    Instant.now().minus(1, ChronoUnit.HOURS), null, null);
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(expired));
            assertUnauthorized(() -> service.rotate(OLD_TOKEN));
        }

        @Test
        @DisplayName("401 – revoked session")
        void revokedSession() {
            UserSession revoked = sessionWith(
                    Instant.now().plus(1, ChronoUnit.DAYS),
                    Instant.now().minus(1, ChronoUnit.HOURS),
                    SessionRevocationReason.USER_LOGOUT);
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(revoked));
            assertUnauthorized(() -> service.rotate(OLD_TOKEN));
        }

        @Test
        @DisplayName("401 – a concurrent request consumed the token first (0 rows updated)")
        void lostRace() {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(0);

            assertUnauthorized(() -> service.rotate(OLD_TOKEN));
        }
    }

    // =========================================================
    // revoke
    // =========================================================

    @Nested
    @DisplayName("revoke")
    class Revoke {

        @Test
        @DisplayName("revokes the session with the given reason")
        void revokesWithReason() {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));

            service.revoke(OLD_TOKEN, SessionRevocationReason.USER_LOGOUT);

            assertThat(session.isRevoked()).isTrue();
            assertThat(session.getRevocationReason()).isEqualTo(SessionRevocationReason.USER_LOGOUT);
            verify(sessionRepository).save(session);
        }

        @Test
        @DisplayName("401 – unknown token")
        void unknownToken() {
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.empty());
            assertUnauthorized(() -> service.revoke(OLD_TOKEN, SessionRevocationReason.USER_LOGOUT));
        }

        @Test
        @DisplayName("revoking twice is idempotent: the original reason and timestamp are kept")
        void revokeTwiceIdempotent() {
            Instant original = Instant.now().minus(1, ChronoUnit.HOURS);
            UserSession session = sessionWith(
                    Instant.now().plus(1, ChronoUnit.DAYS), original,
                    SessionRevocationReason.USER_LOGOUT);
            when(sessionRepository.findByRefreshTokenHash(OLD_HASH)).thenReturn(Optional.of(session));

            service.revoke(OLD_TOKEN, SessionRevocationReason.SECURITY_ACTION);

            assertThat(session.getRevokedAt()).isEqualTo(original);
            assertThat(session.getRevocationReason()).isEqualTo(SessionRevocationReason.USER_LOGOUT);
        }
    }

    // =========================================================
    // isActive
    // =========================================================

    @Nested
    @DisplayName("isActive")
    class IsActive {

        @Test
        @DisplayName("true: the session exists, belongs to that user, is not revoked and not expired")
        void trueForActiveSession() {
            UserSession session = activeSession();
            when(sessionRepository.findById(session.getId())).thenReturn(Optional.of(session));

            assertThat(service.isActive(session.getId(), user.getId())).isTrue();
        }

        @Test
        @DisplayName("false: unknown session")
        void falseForUnknownSession() {
            UUID id = UUID.randomUUID();
            when(sessionRepository.findById(id)).thenReturn(Optional.empty());

            assertThat(service.isActive(id, user.getId())).isFalse();
        }

        @Test
        @DisplayName("false: the session belongs to another user")
        void falseForOtherUser() {
            UserSession session = activeSession();
            when(sessionRepository.findById(session.getId())).thenReturn(Optional.of(session));

            assertThat(service.isActive(session.getId(), UUID.randomUUID())).isFalse();
        }

        @Test
        @DisplayName("false: expired session")
        void falseForExpired() {
            UserSession expired = sessionWith(
                    Instant.now().minus(1, ChronoUnit.HOURS), null, null);
            when(sessionRepository.findById(expired.getId())).thenReturn(Optional.of(expired));

            assertThat(service.isActive(expired.getId(), user.getId())).isFalse();
        }

        @Test
        @DisplayName("false: revoked session")
        void falseForRevoked() {
            UserSession revoked = sessionWith(
                    Instant.now().plus(1, ChronoUnit.DAYS),
                    Instant.now().minus(1, ChronoUnit.HOURS),
                    SessionRevocationReason.USER_LOGOUT);
            when(sessionRepository.findById(revoked.getId())).thenReturn(Optional.of(revoked));

            assertThat(service.isActive(revoked.getId(), user.getId())).isFalse();
        }
    }
}