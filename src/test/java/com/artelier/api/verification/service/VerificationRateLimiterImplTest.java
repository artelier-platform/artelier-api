package com.artelier.api.verification.service;

import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.verification.exception.VerificationRateLimitedException;
import com.artelier.api.verification.service.impl.VerificationRateLimiterImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests: Redis is mocked, nothing leaves the JVM.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("VerificationRateLimiter")
class VerificationRateLimiterImplTest {

    private static final UUID EMAIL_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String KEY = "verification:resend:" + EMAIL_ID;

    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOps;

    @InjectMocks
    private VerificationRateLimiterImpl limiter;

    // =========================================================
    // Contract constants
    // =========================================================

    @Test
    @DisplayName("the contract fixes a 60 s cooldown, the key prefix and the marker value")
    void contractConstants() {
        assertThat(Duration.ofSeconds(60)).isEqualTo(VerificationRateLimiter.COOLDOWN);
        assertThat(VerificationRateLimiter.KEY_PREFIX).isEqualTo("verification:resend:");
        assertThat(VerificationRateLimiter.COOLDOWN_VALUE).isEqualTo("1");
    }

    // =========================================================
    // getRemainingCooldown
    // =========================================================

    @Nested
    @DisplayName("getRemainingCooldown")
    class GetRemainingCooldown {

        @Test
        @DisplayName("400 – null emailId fails fast and Redis is never touched")
        void nullEmailId() {
            assertThatThrownBy(() -> limiter.getRemainingCooldown(null))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("emailId");

            verifyNoInteractions(redis);
        }

        @Test
        @DisplayName("returns the remaining TTL in seconds, read from the namespaced key")
        void positiveTtl() {
            when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(42L);

            assertThat(limiter.getRemainingCooldown(EMAIL_ID)).isEqualTo(Duration.ofSeconds(42));
        }

        @Test
        @DisplayName("ZERO when Redis returns null (e.g. inside a pipeline/transaction)")
        void nullTtl() {
            when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(null);

            assertThat(limiter.getRemainingCooldown(EMAIL_ID)).isEqualTo(Duration.ZERO);
        }

        @ParameterizedTest(name = "ZERO when TTL = {0}")
        @ValueSource(longs = {0L, -1L, -2L})
        @DisplayName("ZERO when the key has no cooldown (0), no expiry (-1) or does not exist (-2)")
        void nonPositiveTtl(long ttl) {
            when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(ttl);

            assertThat(limiter.getRemainingCooldown(EMAIL_ID)).isEqualTo(Duration.ZERO);
        }

        @Test
        @DisplayName("different emails use different keys, so cooldowns are independent")
        void keyIsPerEmail() {
            UUID other = UUID.randomUUID();
            when(redis.getExpire("verification:resend:" + other, TimeUnit.SECONDS)).thenReturn(10L);

            assertThat(limiter.getRemainingCooldown(other)).isEqualTo(Duration.ofSeconds(10));
            verify(redis, never()).getExpire(KEY, TimeUnit.SECONDS);
        }
    }

    // =========================================================
    // tryAcquireOrThrow
    // =========================================================

    @Nested
    @DisplayName("tryAcquireOrThrow")
    class TryAcquireOrThrow {

        @Test
        @DisplayName("400 – null emailId fails fast and Redis is never touched")
        void nullEmailId() {
            assertThatThrownBy(() -> limiter.tryAcquireOrThrow(null))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("emailId");

            verifyNoInteractions(redis);
        }

        @Test
        @DisplayName("acquires with an atomic SET NX using the namespaced key, the marker value and the 60 s TTL")
        void acquires() {
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(KEY, "1", VerificationRateLimiter.COOLDOWN)).thenReturn(true);

            limiter.tryAcquireOrThrow(EMAIL_ID);

            verify(valueOps).setIfAbsent(KEY, "1", Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("a successful acquire does not query the TTL")
        void acquireDoesNotReadTtl() {
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

            limiter.tryAcquireOrThrow(EMAIL_ID);

            verify(redis, never()).getExpire(anyString(), any(TimeUnit.class));
        }

        @Test
        @DisplayName("429 – cooldown active: carries the emailId and the remaining time as retryAfter")
        void cooldownActive() {
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(KEY, "1", VerificationRateLimiter.COOLDOWN)).thenReturn(false);
            when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(33L);

            assertThatThrownBy(() -> limiter.tryAcquireOrThrow(EMAIL_ID))
                    .isInstanceOfSatisfying(VerificationRateLimitedException.class, ex -> {
                        assertThat(ex.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                        assertThat(ex.getEmailId()).isEqualTo(EMAIL_ID);
                        assertThat(ex.getRetryAfter()).isEqualTo(Duration.ofSeconds(33));
                    });
        }

        @Test
        @DisplayName("429 – a null reply from Redis is treated as 'not acquired', never as success")
        void nullReplyIsNotAcquired() {
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(KEY, "1", VerificationRateLimiter.COOLDOWN)).thenReturn(null);
            when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(5L);

            assertThatThrownBy(() -> limiter.tryAcquireOrThrow(EMAIL_ID))
                    .isInstanceOf(VerificationRateLimitedException.class);
        }

        @Test
        @DisplayName("429 – if the key expired between SET NX and the TTL read, retryAfter is ZERO (not negative)")
        void keyExpiredBetweenCalls() {
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(KEY, "1", VerificationRateLimiter.COOLDOWN)).thenReturn(false);
            when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(-2L);

            assertThatThrownBy(() -> limiter.tryAcquireOrThrow(EMAIL_ID))
                    .isInstanceOfSatisfying(VerificationRateLimitedException.class,
                            ex -> assertThat(ex.getRetryAfter()).isEqualTo(Duration.ZERO));
        }

        @Test
        @DisplayName("the thrown exception is an ArtelierException so the global handler picks it up")
        void isArtelierException() {
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
            when(redis.getExpire(anyString(), any(TimeUnit.class))).thenReturn(1L);

            assertThatThrownBy(() -> limiter.tryAcquireOrThrow(EMAIL_ID))
                    .isInstanceOf(ArtelierException.class);
        }
    }
}