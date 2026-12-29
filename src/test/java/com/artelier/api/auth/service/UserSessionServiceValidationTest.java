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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Complements {@link UserSessionServiceTest} and {@link UserSessionReuseDetectionTest}
 * with input validation, user-status checks, cascade revocation rules and
 * defensive branches.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserSessionService - validation, user status and cascade revocation")
class UserSessionServiceValidationTest {

    private static final String TOKEN = "some-refresh-token";
    private static final String HASH = "hash:" + TOKEN;
    private static final int REFRESH_DAYS = 7;

    @Mock private UserSessionRepository sessionRepository;
    @Mock private RefreshTokenHasher hasher;
    @Mock private UserSessionMapper userSessionMapper;
    @Mock private SessionCacheService sessionCacheService;

    private UserSessionServiceImpl service;
    private User user;

    @BeforeEach
    void setUp() {
        JwtProperties jwt = new JwtProperties();
        jwt.setRefreshExpirationDays(REFRESH_DAYS);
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

        lenient().when(sessionRepository.save(any(UserSession.class)))
                .thenAnswer(inv -> {
                    UserSession s = inv.getArgument(0);
                    if (s.getId() == null) {
                        s.setId(UUID.randomUUID());
                    }
                    return s;
                });

        user = User.builder()
                .id(UUID.randomUUID())
                .username("Geronimo01")
                .status(UserStatus.ACTIVE)
                .build();
    }

    private UserSession activeSession() {
        return UserSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .refreshTokenHash(HASH)
                .expiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .build();
    }

    private static void assertStatus(Runnable action, HttpStatus expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(expected));
    }

    // =========================================================
    // create
    // =========================================================

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("400 – null user, and nothing is persisted")
        void nullUser() {
            assertStatus(() -> service.create(null), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("the persisted session stores the HASH (never the raw token) and belongs to the user")
        void storesHashNotRawToken() {
            var issued = service.create(user);

            ArgumentCaptor<UserSession> captor = ArgumentCaptor.forClass(UserSession.class);
            verify(sessionRepository).save(captor.capture());
            UserSession saved = captor.getValue();

            assertThat(saved.getRefreshTokenHash()).isEqualTo("hash:" + issued.refreshToken());
            assertThat(saved.getRefreshTokenHash()).isNotEqualTo(issued.refreshToken());
            assertThat(saved.getUser()).isSameAs(user);
            assertThat(saved.getPreviousRefreshTokenHash()).isNull();
            assertThat(saved.isRevoked()).isFalse();
            assertThat(issued.session()).isSameAs(saved);
        }

        @Test
        @DisplayName("expires exactly refresh-expiration-days after creation; createdAt and lastUsedAt match")
        void expirationAndTimestamps() {
            Instant before = Instant.now();

            var issued = service.create(user);

            Instant after = Instant.now();
            UserSession session = issued.session();

            assertThat(session).isNotNull();
            assertThat(session.getId()).isNotNull();

            assertThat(session.getExpiresAt())
                    .isBetween(before.plus(REFRESH_DAYS, ChronoUnit.DAYS),
                            after.plus(REFRESH_DAYS, ChronoUnit.DAYS));

            assertThat(session.getCreatedAt())
                    .isBetween(before, after);

            assertThat(session.getLastUsedAt())
                    .isNotNull()
                    .isEqualTo(session.getCreatedAt());
        }
    }

    // =========================================================
    // rotate
    // =========================================================

    @Nested
    @DisplayName("rotate")
    class Rotate {

        @ParameterizedTest(name = "400 – blank token: [{0}]")
        @ValueSource(strings = {"", " ", "   ", "\t", "\n"})
        @DisplayName("400 – blank token, and the repository is never queried")
        void blankToken(String token) {
            assertStatus(() -> service.rotate(token), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("401 – PENDING_VERIFICATION user cannot refresh, and nothing is rotated or revoked")
        void pendingVerificationUser() {
            user.setStatus(UserStatus.PENDING_VERIFICATION);
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));

            assertStatus(() -> service.rotate(TOKEN), HttpStatus.UNAUTHORIZED);

            verify(sessionRepository, never()).rotateRefreshTokenHash(any(), any(), any());
            verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
        }

        @Test
        @DisplayName("401 – SUSPENDED user cannot refresh, and nothing is rotated or revoked")
        void suspendedUser() {
            user.setStatus(UserStatus.SUSPENDED);
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));

            assertStatus(() -> service.rotate(TOKEN), HttpStatus.UNAUTHORIZED);

            verify(sessionRepository, never()).rotateRefreshTokenHash(any(), any(), any());
            verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
        }

        @Test
        @DisplayName("ACTIVE user rotates successfully (guards against the isActive() inversion being 'fixed' wrongly)")
        void activeUserRotates() {
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

            var result = service.rotate(TOKEN);

            assertThat(result.refreshToken()).isNotBlank().isNotEqualTo(TOKEN);
        }

        @Test
        @DisplayName("500 – the hash matched more than one session (data integrity violation)")
        void multipleRowsUpdated() {
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(2);

            assertStatus(() -> service.rotate(TOKEN), HttpStatus.INTERNAL_SERVER_ERROR);
        }

        @Test
        @DisplayName("the NEW hash is derived from the NEW token returned to the client")
        void newHashMatchesNewToken() {
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

            var result = service.rotate(TOKEN);

            verify(sessionRepository).rotateRefreshTokenHash(
                    eq(HASH), eq("hash:" + result.refreshToken()), any(Instant.class));
        }

        @Test
        @DisplayName("successive rotations issue different tokens")
        void tokensDifferBetweenRotations() {
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

            String first = service.rotate(TOKEN).refreshToken();
            String second = service.rotate(TOKEN).refreshToken();

            assertThat(first).isNotEqualTo(second);
        }
    }

    // =========================================================
    // revoke
    // =========================================================

    @Nested
    @DisplayName("revoke")
    class Revoke {

        @Test
        @DisplayName("400 – null token, and the repository is never queried")
        void nullToken() {
            assertStatus(() -> service.revoke(null, SessionRevocationReason.USER_LOGOUT),
                    HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @ParameterizedTest(name = "{0} revokes only the target session")
        @EnumSource(value = SessionRevocationReason.class,
                names = {"USER_LOGOUT", "SESSION_EXPIRED"})
        @DisplayName("benign reasons never cascade to the user's other sessions")
        void benignReasonsDoNotCascade(SessionRevocationReason reason) {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(session));

            service.revoke(TOKEN, reason);

            assertThat(session.isRevoked()).isTrue();
            assertThat(session.getRevocationReason()).isEqualTo(reason);
            verify(sessionRepository).save(session);
            verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
        }

        @ParameterizedTest(name = "{0} revokes ALL sessions of the owner")
        @EnumSource(value = SessionRevocationReason.class,
                mode = EnumSource.Mode.EXCLUDE,
                names = {"USER_LOGOUT", "SESSION_EXPIRED"})
        @DisplayName("every other reason cascades to all the owner's sessions with that same reason")
        void otherReasonsCascade(SessionRevocationReason reason) {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(session));

            service.revoke(TOKEN, reason);

            assertThat(session.getRevocationReason()).isEqualTo(reason);
            verify(sessionRepository).save(session);
            verify(sessionRepository).revokeAllByUserId(
                    eq(user.getId()), any(Instant.class), eq(reason));
        }

        @Test
        @DisplayName("401 – unknown token never cascades")
        void unknownTokenDoesNotCascade() {
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.empty());

            assertStatus(() -> service.revoke(TOKEN, SessionRevocationReason.SECURITY_ACTION),
                    HttpStatus.UNAUTHORIZED);

            verify(sessionRepository, never()).save(any());
            verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
        }
    }

    // =========================================================
    // isActive
    // =========================================================

    @Nested
    @DisplayName("isActive")
    class IsActive {

        @Test
        @DisplayName("400 – null sessionId, and the repository is never queried")
        void nullSessionId() {
            assertStatus(() -> service.isActive(null, user.getId()), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("400 – null userId, and the repository is never queried")
        void nullUserId() {
            assertStatus(() -> service.isActive(UUID.randomUUID(), null), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("400 – both ids null")
        void bothNull() {
            assertStatus(() -> service.isActive(null, null), HttpStatus.BAD_REQUEST);
        }
    }

    // =========================================================
    // session cache eviction
    // =========================================================

    @Nested
    @DisplayName("session cache eviction")
    class CacheEviction {

        private final UUID otherSessionId = UUID.randomUUID();

        @Test
        @DisplayName("logout evicts only the target session")
        void logoutEvictsOnlyTarget() {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(session));

            service.revoke(TOKEN, SessionRevocationReason.USER_LOGOUT);

            verify(sessionCacheService).evict(session.getId());
            verifyNoMoreInteractions(sessionCacheService);
        }

        @Test
        @DisplayName("revokeAll evicts every session of the user")
        void revokeAllEvictsEverySession() {
            UUID sessionId = UUID.randomUUID();
            when(sessionRepository.findIdsByUserId(user.getId()))
                    .thenReturn(List.of(sessionId, otherSessionId));

            service.revokeAll(user.getId(), SessionRevocationReason.SECURITY_ACTION);

            verify(sessionCacheService).evict(sessionId);
            verify(sessionCacheService).evict(otherSessionId);
        }

        @Test
        @DisplayName("a successful rotation evicts the session")
        void rotationEvicts() {
            UserSession session = activeSession();
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(session));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(1);

            service.rotate(TOKEN);

            verify(sessionCacheService).evict(session.getId());
        }

        @Test
        @DisplayName("a failed rotation evicts nothing")
        void failedRotationDoesNotEvict() {
            when(sessionRepository.findByRefreshTokenHash(HASH)).thenReturn(Optional.of(activeSession()));
            when(sessionRepository.rotateRefreshTokenHash(any(), any(), any())).thenReturn(0);

            assertStatus(() -> service.rotate(TOKEN), HttpStatus.UNAUTHORIZED);

            verifyNoInteractions(sessionCacheService);
        }
    }
}