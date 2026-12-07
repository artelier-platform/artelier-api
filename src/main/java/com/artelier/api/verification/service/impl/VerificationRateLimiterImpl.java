package com.artelier.api.verification.service.impl;

import com.artelier.api.verification.exception.VerificationRateLimitedException;
import com.artelier.api.verification.service.VerificationRateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.artelier.api.shared.util.Arguments.requireNonNull;

/**
 * Redis-backed {@link VerificationRateLimiter} implementation using atomic
 * {@code SET NX} with expiration ({@code setIfAbsent}) to enforce per-email
 * verification resend cooldowns.
 */
@Service
@RequiredArgsConstructor
public class VerificationRateLimiterImpl implements VerificationRateLimiter {

    /**
     * Redis template used to store and expire rate-limit keys.
     */
    private final StringRedisTemplate redis;

    @Override
    public Duration getRemainingCooldown(UUID emailId) {
        requireNonNull(emailId, "emailId");

        String key = KEY_PREFIX + emailId;

        Long remaining = redis.getExpire(
                key,
                TimeUnit.SECONDS
        );

        if (remaining == null || remaining <= 0) {
            return Duration.ZERO;
        }

        return Duration.ofSeconds(remaining);
    }

    /**
     * Attempts to set the rate-limit key for {@code emailId} only if absent,
     * applying {@link #COOLDOWN} as its TTL.
     *
     * @param emailId unique identifier of the target email record; must not be {@code null}
     */
    @Override
    public void tryAcquireOrThrow(UUID emailId) {
        requireNonNull(emailId, "emailId");

        String key = KEY_PREFIX + emailId;
        Boolean acquired = redis.opsForValue().setIfAbsent(key, COOLDOWN_VALUE, COOLDOWN);

        if (acquired == null || !acquired) {
            throw VerificationRateLimitedException.of(emailId, getRemainingCooldown(emailId));
        }
    }
}