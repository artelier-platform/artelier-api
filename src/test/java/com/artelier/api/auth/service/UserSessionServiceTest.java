package com.artelier.api.auth.service;

import com.artelier.api.auth.entity.UserSession;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.mapper.UserSessionMapper;
import com.artelier.api.auth.model.IssuedSession;
import com.artelier.api.auth.repository.UserSessionRepository;
import com.artelier.api.auth.service.impl.UserSessionServiceImpl;
import com.artelier.api.auth.util.RefreshTokenHasher;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UserSessionServiceImpl}: session creation, refresh token
 * rotation, reuse detection, revocation rules, activity checks and session cache
 * eviction.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserSessionService")
class UserSessionServiceTest {

    /** Length of 32 random bytes encoded as unpadded base64url. */
    private static final int MIN_TOKEN_LENGTH = 43;
    private static final String HASH_PREFIX = "hash:";

    @Mock private UserSessionRepository sessionRepository;
    @Mock private RefreshTokenHasher hasher;
    @Mock private UserSessionMapper userSessionMapper;
    @Mock private SessionCacheService sessionCacheService;

    private UserSessionServiceImpl service;
    private User user;
    private int refreshDays;
    private String token;
    private String tokenHash;

    @BeforeEach
    void setUp() {
        refreshDays = RandomData.intBetween(1, 30);
        token = RandomData.token();
        tokenHash = HASH_PREFIX + token;

        JwtProperties jwt = new JwtProperties();
        jwt.setRefreshExpirationDays(refreshDays);
        service = new UserSessionServiceImpl(sessionRepository, hasher, jwt,
                userSessionMapper, sessionCacheService);

        user = User.builder()
                .id(UUID.randomUUID())
                .username(RandomData.username())
                .status(UserStatus.ACTIVE)
                .build();

        lenient().when(hasher.hash(anyString()))
                .thenAnswer(invocation -> HASH_PREFIX + invocation.getArgument(0));
        lenient().when(sessionRepository.save(any(UserSession.class)))
                .thenAnswer(returnsFirstArg());

        // Mimics MapStruct plus the JPA @PrePersist callback
        lenient().when(userSessionMapper.toEntity(any(User.class), anyString(), any(Instant.class)))
                .thenAnswer(invocation -> {
                    Instant now = Instant.now();
                    return UserSession.builder()
                            .id(UUID.randomUUID())
                            .user(invocation.getArgument(0))
                            .refreshTokenHash(invocation.getArgument(1))
                            .createdAt(now)
                            .lastUsedAt(now)
                            .expiresAt(invocation.getArgument(2))
                            .build();
                });
    }

    // --------------------------------------------------
    // create
    // --------------------------------------------------

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("400 - null user, nothing is persisted")
        void nullUser() {
            assertStatus(() -> service.create(null), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository, userSessionMapper, hasher);
        }

        @Test
        @DisplayName("persists only the hash of the token, for the given user, not revoked")
        void persistsHashOnly() {
            IssuedSession issued = service.create(user);

            ArgumentCaptor<UserSession> captor = ArgumentCaptor.forClass(UserSession.class);
            verify(sessionRepository).save(captor.capture());
            UserSession saved = captor.getValue();

            assertThat(issued.refreshToken()).hasSizeGreaterThanOrEqualTo(MIN_TOKEN_LENGTH);
            assertThat(saved.getRefreshTokenHash())
                    .isEqualTo(HASH_PREFIX + issued.refreshToken())
                    .isNotEqualTo(issued.refreshToken());
            assertThat(saved.getPreviousRefreshTokenHash()).isNull();
            assertThat(saved.getUser()).isSameAs(user);
            assertThat(saved.isRevoked()).isFalse();
            assertThat(issued.session()).isSameAs(saved);
        }

        @Test
        @DisplayName("expires after the configured number of days")
        void expiresAfterConfiguredDays() {
            Instant before = Instant.now();

            UserSession session = service.create(user).session();

            Instant after = Instant.now();
            assertThat(session.getExpiresAt()).isBetween(
                    before.plus(refreshDays, ChronoUnit.DAYS),
                    after.plus(refreshDays, ChronoUnit.DAYS));
        }

        @Test
        @DisplayName("several sessions are independent: new tokens, no revocation")
        void sessionsAreIndependent() {
            String first = service.create(user).refreshToken();
            String second = service.create(user).refreshToken();

            assertThat(first).isNotEqualTo(second);
            verify(sessionRepository, times(2)).save(any(UserSession.class));
            verifyNothingRevoked();
        }

        @Test
        @DisplayName("a persistence failure is propagated untouched")
        void persistenceFailurePropagates() {
            RuntimeException failure = new IllegalStateException(RandomData.token());
            when(sessionRepository.save(any(UserSession.class))).thenThrow(failure);

            assertThatThrownBy(() -> service.create(user)).isSameAs(failure);
        }
    }

    // --------------------------------------------------
    // rotate
    // --------------------------------------------------

    @Nested
    @DisplayName("rotate")
    class Rotate {

        @ParameterizedTest(name = "[{index}] [{0}]")
        @NullSource
        @ValueSource(strings = {"", " ", "   ", "\t", "\n"})
        @DisplayName("400 - null or blank token, the repository is never queried")
        void nullOrBlankToken(String invalidToken) {
            assertStatus(() -> service.rotate(invalidToken), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("swaps the hash atomically, returns the matching new token and evicts the cache")
        void rotatesAtomically() {
            UserSession session = givenCurrentSession(activeSession());
            givenRotationUpdates(1);

            IssuedSession result = service.rotate(token);

            assertThat(result.session()).isSameAs(session);
            assertThat(result.refreshToken())
                    .hasSizeGreaterThanOrEqualTo(MIN_TOKEN_LENGTH)
                    .isNotEqualTo(token);
            verify(sessionRepository).rotateRefreshTokenHash(
                    eq(tokenHash), eq(HASH_PREFIX + result.refreshToken()), any(Instant.class));
            verify(sessionRepository).rotateRefreshTokenHash(
                    eq(tokenHash), argThat(hash -> !tokenHash.equals(hash)), any(Instant.class));
            verify(sessionCacheService).evict(session.getId());
        }

        @Test
        @DisplayName("a normal rotation never queries the previous hash")
        void noReuseLookupOnNormalRotation() {
            givenCurrentSession(activeSession());
            givenRotationUpdates(1);

            service.rotate(token);

            verify(sessionRepository, never()).findByPreviousRefreshTokenHash(anyString());
            verifyNothingRevoked();
        }

        @Test
        @DisplayName("successive rotations issue different tokens")
        void successiveRotationsDiffer() {
            givenCurrentSession(activeSession());
            givenRotationUpdates(1);

            String first = service.rotate(token).refreshToken();
            String second = service.rotate(token).refreshToken();

            assertThat(first).isNotEqualTo(second);
        }

        @Test
        @DisplayName("401 - unknown token (neither current nor previous) revokes nobody")
        void unknownToken() {
            when(sessionRepository.findByRefreshTokenHash(tokenHash)).thenReturn(Optional.empty());
            when(sessionRepository.findByPreviousRefreshTokenHash(tokenHash)).thenReturn(Optional.empty());

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            verifyNothingRevoked();
            verifyNoInteractions(sessionCacheService);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = UserStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
        @DisplayName("401 - a non active user cannot refresh, nothing is rotated or revoked")
        void nonActiveUser(UserStatus status) {
            user.setStatus(status);
            givenCurrentSession(activeSession());

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            verifyNothingRotated();
            verifyNothingRevoked();
        }

        @Test
        @DisplayName("401 - an expired session is marked SESSION_EXPIRED and evicted, without cascade")
        void expiredSession() {
            UserSession session = givenCurrentSession(expiredActiveSession());

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            assertThat(session.getRevokedAt()).isNotNull();
            assertThat(session.getRevocationReason()).isEqualTo(SessionRevocationReason.SESSION_EXPIRED);
            verify(sessionRepository).save(session);
            verify(sessionCacheService).evict(session.getId());
            verifyNothingRotated();
            verifyNothingRevoked();
        }

        @Test
        @DisplayName("401 - a concurrent request consumed the token first: no cascade, no eviction")
        void lostRace() {
            givenCurrentSession(activeSession());
            givenRotationUpdates(0);

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            verifyNothingRevoked();
            verifyNoInteractions(sessionCacheService);
        }

        @Test
        @DisplayName("500 - more than one row updated, without leaking tokens or hashes")
        void multipleRowsUpdated() {
            givenCurrentSession(activeSession());
            givenRotationUpdates(RandomData.intBetween(2, 10));

            assertThatThrownBy(() -> service.rotate(token))
                    .isInstanceOfSatisfying(ArtelierException.class, ex -> {
                        assertThat(ex.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                        assertThat(ex.getMessage())
                                .doesNotContain(token)
                                .doesNotContain(HASH_PREFIX);
                    });
            verifyNoInteractions(sessionCacheService);
        }

        @Test
        @DisplayName("keeps security writes: the transaction does not roll back on ArtelierException")
        void doesNotRollBackOnArtelierException() throws NoSuchMethodException {
            Transactional transactional = UserSessionServiceImpl.class
                    .getMethod("rotate", String.class)
                    .getAnnotation(Transactional.class);

            assertThat(transactional).isNotNull();
            assertThat(Arrays.stream(transactional.noRollbackFor())
                    .anyMatch(ArtelierException.class::equals)).isTrue();
        }
    }

    // --------------------------------------------------
    // rotate: reuse and compromise detection
    // --------------------------------------------------

    @Nested
    @DisplayName("rotate - reuse and compromise detection")
    class ReuseDetection {

        @Test
        @DisplayName("401 - an already rotated token revokes all sessions and issues nothing")
        void reuseRevokesAllSessions() {
            givenPreviousHashMatch();

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            verifyRevokedAll(SessionRevocationReason.SECURITY_ACTION);
            verifyNothingRotated();
        }

        @Test
        @DisplayName("the same token twice: first rotation works, second revokes the sessions")
        void secondRotationFails() {
            when(sessionRepository.findByRefreshTokenHash(tokenHash))
                    .thenReturn(Optional.of(activeSession()))
                    .thenReturn(Optional.empty());
            givenRotationUpdates(1);
            givenPreviousHashMatch();

            IssuedSession first = service.rotate(token);

            assertThat(first.refreshToken()).isNotEqualTo(token);
            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);
            verifyRevokedAll(SessionRevocationReason.SECURITY_ACTION);
        }

        @Test
        @DisplayName("401 - a revoked session presented again revokes all sessions")
        void revokedSessionIsCompromise() {
            givenCurrentSession(revoked(activeSession()));

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            verifyRevokedAll(SessionRevocationReason.SECURITY_ACTION);
            verifyNothingRotated();
        }

        @Test
        @DisplayName("401 - expiry does not mask a revoked session")
        void revokedAndExpiredIsCompromise() {
            givenCurrentSession(revoked(expiredActiveSession()));

            assertStatus(() -> service.rotate(token), HttpStatus.UNAUTHORIZED);

            verifyRevokedAll(SessionRevocationReason.SECURITY_ACTION);
        }

        @Test
        @DisplayName("singular message when one session is revoked after reuse")
        void reuseSingularMessage() {
            givenPreviousHashMatch();
            givenBulkRevocationAffects(1);

            assertUnauthorizedMessage(() -> service.rotate(token),
                    "Refresh token compromised; 1 session was revoked.");
        }

        @Test
        @DisplayName("plural message when several sessions are revoked after reuse")
        void reusePluralMessage() {
            int count = RandomData.intBetween(2, 10);
            givenPreviousHashMatch();
            givenBulkRevocationAffects(count);

            assertUnauthorizedMessage(() -> service.rotate(token),
                    "Refresh token compromised; " + count + " sessions were revoked.");
        }

        @Test
        @DisplayName("singular message when one session is revoked for a revoked session")
        void revokedSingularMessage() {
            givenCurrentSession(revoked(activeSession()));
            givenBulkRevocationAffects(1);

            assertUnauthorizedMessage(() -> service.rotate(token),
                    "Session already revoked; 1 session was revoked.");
        }

        @Test
        @DisplayName("plural message when several sessions are revoked for a revoked session")
        void revokedPluralMessage() {
            int count = RandomData.intBetween(2, 10);
            givenCurrentSession(revoked(activeSession()));
            givenBulkRevocationAffects(count);

            assertUnauthorizedMessage(() -> service.rotate(token),
                    "Session already revoked; " + count + " sessions were revoked.");
        }
    }

    // --------------------------------------------------
    // revoke
    // --------------------------------------------------

    @Nested
    @DisplayName("revoke")
    class Revoke {

        @Test
        @DisplayName("400 - null token, the repository is never queried")
        void nullToken() {
            assertStatus(() -> service.revoke(null, SessionRevocationReason.USER_LOGOUT),
                    HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(SessionRevocationReason.class)
        @DisplayName("401 - unknown token never writes nor cascades")
        void unknownToken(SessionRevocationReason reason) {
            when(sessionRepository.findByRefreshTokenHash(tokenHash)).thenReturn(Optional.empty());

            assertStatus(() -> service.revoke(token, reason), HttpStatus.UNAUTHORIZED);

            verify(sessionRepository, never()).save(any(UserSession.class));
            verifyNothingRevoked();
            verifyNoInteractions(sessionCacheService);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = SessionRevocationReason.class, names = {"USER_LOGOUT", "SESSION_EXPIRED"})
        @DisplayName("benign reasons revoke and evict only the target session")
        void benignReasonsDoNotCascade(SessionRevocationReason reason) {
            UserSession session = givenCurrentSession(activeSession());

            service.revoke(token, reason);

            assertThat(session.isRevoked()).isTrue();
            assertThat(session.getRevocationReason()).isEqualTo(reason);
            verify(sessionRepository).save(session);
            verify(sessionCacheService).evict(session.getId());
            verifyNoMoreInteractions(sessionCacheService);
            verifyNothingRevoked();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = SessionRevocationReason.class, mode = EnumSource.Mode.EXCLUDE,
                names = {"USER_LOGOUT", "SESSION_EXPIRED"})
        @DisplayName("any other reason cascades to all the owner's sessions")
        void otherReasonsCascade(SessionRevocationReason reason) {
            UserSession session = givenCurrentSession(activeSession());

            service.revoke(token, reason);

            assertThat(session.getRevocationReason()).isEqualTo(reason);
            verify(sessionRepository).save(session);
            verifyRevokedAll(reason);
        }

        @Test
        @DisplayName("revoking twice keeps the original reason and timestamp")
        void revokeTwiceIsIdempotent() {
            UserSession session = givenCurrentSession(revoked(activeSession()));
            Instant original = session.getRevokedAt();

            service.revoke(token, SessionRevocationReason.SECURITY_ACTION);

            assertThat(session.getRevokedAt()).isEqualTo(original);
            assertThat(session.getRevocationReason()).isEqualTo(SessionRevocationReason.USER_LOGOUT);
        }
    }

    // --------------------------------------------------
    // revokeAll
    // --------------------------------------------------

    @Nested
    @DisplayName("revokeAll")
    class RevokeAll {

        @Test
        @DisplayName("delegates with the user and reason, returns the count and evicts every session")
        void delegatesAndEvicts() {
            SessionRevocationReason reason = RandomData.element(SessionRevocationReason.values());
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            int count = RandomData.intBetween(1, 10);
            when(sessionRepository.findIdsByUserId(user.getId())).thenReturn(List.of(firstId, secondId));
            givenBulkRevocationAffects(count);

            int result = service.revokeAll(user.getId(), reason);

            assertThat(result).isEqualTo(count);
            verifyRevokedAll(reason);
            verify(sessionCacheService).evict(firstId);
            verify(sessionCacheService).evict(secondId);
            verifyNoMoreInteractions(sessionCacheService);
        }

        @Test
        @DisplayName("a user without sessions returns zero and evicts nothing")
        void userWithoutSessions() {
            int result = service.revokeAll(user.getId(), SessionRevocationReason.SECURITY_ACTION);

            assertThat(result).isZero();
            verifyNoInteractions(sessionCacheService);
        }
    }

    // --------------------------------------------------
    // isActive
    // --------------------------------------------------

    @Nested
    @DisplayName("isActive")
    class IsActive {

        @Test
        @DisplayName("400 - null session id")
        void nullSessionId() {
            UUID userId = user.getId();

            assertStatus(() -> service.isActive(null, userId), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("400 - null user id")
        void nullUserId() {
            UUID sessionId = UUID.randomUUID();

            assertStatus(() -> service.isActive(sessionId, null), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("400 - both ids null")
        void bothIdsNull() {
            assertStatus(() -> service.isActive(null, null), HttpStatus.BAD_REQUEST);

            verifyNoInteractions(sessionRepository);
        }

        @Test
        @DisplayName("true for an existing, owned, valid session")
        void activeForOwner() {
            UserSession session = givenStoredSession(activeSession());

            assertThat(service.isActive(session.getId(), user.getId())).isTrue();
        }

        @Test
        @DisplayName("false for an unknown session")
        void unknownSession() {
            UUID sessionId = UUID.randomUUID();
            when(sessionRepository.findById(sessionId)).thenReturn(Optional.empty());

            assertThat(service.isActive(sessionId, user.getId())).isFalse();
        }

        @Test
        @DisplayName("false for a session owned by another user (access control)")
        void sessionOfAnotherUser() {
            UserSession session = givenStoredSession(activeSession());

            assertThat(service.isActive(session.getId(), UUID.randomUUID())).isFalse();
        }

        @Test
        @DisplayName("false for an expired session")
        void expiredSession() {
            UserSession session = givenStoredSession(expiredActiveSession());

            assertThat(service.isActive(session.getId(), user.getId())).isFalse();
        }

        @Test
        @DisplayName("false for a revoked session")
        void revokedSession() {
            UserSession session = givenStoredSession(revoked(activeSession()));

            assertThat(service.isActive(session.getId(), user.getId())).isFalse();
        }
    }

    // --------------------------------------------------
    // cache eviction inside a transaction
    // --------------------------------------------------

    @Nested
    @DisplayName("cache eviction with an active transaction")
    class TransactionalEviction {

        @BeforeEach
        void startSynchronization() {
            TransactionSynchronizationManager.initSynchronization();
        }

        @AfterEach
        void clearSynchronization() {
            TransactionSynchronizationManager.clearSynchronization();
        }

        @Test
        @DisplayName("eviction waits until the transaction commits")
        void evictsOnlyAfterCommit() {
            UserSession session = givenCurrentSession(activeSession());

            service.revoke(token, SessionRevocationReason.USER_LOGOUT);

            verifyNoInteractions(sessionCacheService);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(sessionCacheService).evict(session.getId());
        }
    }

    // --------------------------------------------------
    // Fixtures and helpers
    // --------------------------------------------------

    private UserSession activeSession() {
        return UserSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .refreshTokenHash(tokenHash)
                .expiresAt(Instant.now().plus(RandomData.intBetween(1, 30), ChronoUnit.DAYS))
                .build();
    }

    private UserSession expiredActiveSession() {
        UserSession session = activeSession();
        session.setExpiresAt(Instant.now().minus(RandomData.intBetween(1, 48), ChronoUnit.HOURS));
        return session;
    }

    private static UserSession revoked(UserSession session) {
        session.revoke(SessionRevocationReason.USER_LOGOUT);
        return session;
    }

    private UserSession givenCurrentSession(UserSession session) {
        when(sessionRepository.findByRefreshTokenHash(tokenHash)).thenReturn(Optional.of(session));
        return session;
    }

    private UserSession givenStoredSession(UserSession session) {
        when(sessionRepository.findById(session.getId())).thenReturn(Optional.of(session));
        return session;
    }

    private void givenPreviousHashMatch() {
        UserSession rotated = activeSession();
        rotated.setRefreshTokenHash(HASH_PREFIX + RandomData.token());
        rotated.setPreviousRefreshTokenHash(tokenHash);
        when(sessionRepository.findByPreviousRefreshTokenHash(tokenHash)).thenReturn(Optional.of(rotated));
    }

    private void givenRotationUpdates(int rows) {
        when(sessionRepository.rotateRefreshTokenHash(eq(tokenHash), anyString(), any(Instant.class)))
                .thenReturn(rows);
    }

    private void givenBulkRevocationAffects(int rows) {
        when(sessionRepository.revokeAllByUserId(eq(user.getId()), any(Instant.class),
                any(SessionRevocationReason.class))).thenReturn(rows);
    }

    private void verifyRevokedAll(SessionRevocationReason reason) {
        verify(sessionRepository).revokeAllByUserId(eq(user.getId()), any(Instant.class), eq(reason));
    }

    private void verifyNothingRevoked() {
        verify(sessionRepository, never()).revokeAllByUserId(any(), any(), any());
    }

    private void verifyNothingRotated() {
        verify(sessionRepository, never()).rotateRefreshTokenHash(any(), any(), any());
    }

    private static void assertStatus(ThrowingCallable action, HttpStatus expected) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(expected));
    }

    private static void assertUnauthorizedMessage(ThrowingCallable action, String message) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage(message);
    }

    /** Random values for fixtures whose exact content is irrelevant to the test. */
    private static final class RandomData {

        private RandomData() {
        }

        static String token() {
            return "token-" + UUID.randomUUID();
        }

        static String username() {
            return "user" + intBetween(1_000, 9_999);
        }

        static int intBetween(int min, int max) {
            return ThreadLocalRandom.current().nextInt(min, max + 1);
        }

        static <T> T element(T[] values) {
            return values[ThreadLocalRandom.current().nextInt(values.length)];
        }
    }
}