package com.artelier.api.verification.service.impl;

import com.artelier.api.verification.exception.VerificationResendTooSoonException;
import com.artelier.api.verification.service.VerificationResendCooldown;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * Redis-backed implementation of {@link VerificationResendCooldown}.
 *
 * <p>Uses an atomic {@code SET NX EX}: the first call within the window
 * succeeds and sets the key with a TTL; any later call within that window
 * finds the key present and is rejected. The check and the write are a single
 * Redis operation, so concurrent requests cannot both pass, which satisfies
 * the atomicity contract of {@link VerificationResendCooldown} even in a
 * multi-instance deployment.</p>
 *
 * <h2>Storage layout</h2>
 * <p>Each email record is represented by a single key of the form
 * {@code verification:resend:<emailId>} with a value of {@code "1"} and a
 * TTL equal to the cooldown window. The key is <em>not</em> deleted on
 * success: its natural expiry is what releases the cooldown. This avoids a
 * second round-trip and ensures the cooldown cannot be released earlier than
 * intended by a racing thread.</p>
 *
 * <h2>Cooldown window</h2>
 * <p>The window is a hard-coded constant
 * ({@link #COOLDOWN}, currently 60 seconds). If the value needs to be tuned
 * per environment or made configurable at runtime, it should be promoted to a
 * {@code @ConfigurationProperties} bean; the rest of the class is agnostic to
 * the actual duration.</p>
 *
 * <h2>Failure behavior</h2>
 * <p>If Redis is unreachable, the underlying client throws a
 * {@code RedisConnectionFailureException} (or a subclass), which propagates
 * unchanged. This is deliberate: failing closed (rejecting the resend) would
 * leak the cooldown state to the caller, while failing open (allowing the
 * resend) would defeat the protection. Propagating the error surfaces the
 * infrastructure problem to the global exception handler, which maps it to a
 * 5xx response.</p>
 */
@Service
@RequiredArgsConstructor
public class VerificationResendCooldownImpl implements VerificationResendCooldown {

    /**
     * Length of the cooldown window. A request that arrives before this
     * duration has elapsed since the last successful acquisition is rejected.
     */
    private static final Duration COOLDOWN = Duration.ofSeconds(60);

    /**
     * Prefix applied to every Redis key managed by this implementation.
     * Scoping keys under a dedicated prefix avoids collisions with other
     * features sharing the same Redis instance and makes it possible to
     * inspect or flush verification-related keys in isolation.
     */
    private static final String KEY_PREFIX = "verification:resend:";

    /**
     * Value stored in Redis for an active cooldown entry. It is never read
     * back; only the key's presence matters. Using a constant value instead
     * of, say, a timestamp keeps the write payload minimal and avoids
     * clock-skew issues between application instances.
     */
    private static final String COOLDOWN_VALUE = "1";

    private final StringRedisTemplate redis;

    /**
     * {@inheritDoc}
     *
     * <p>Implemented as a single {@code SET key value NX EX ttl} via
     * {@link StringRedisTemplate#opsForValue()} and
     * {@code setIfAbsent(key, value, timeout)}. The returned {@link Boolean}
     * is {@code true} if the key was set (acquisition succeeded) and
     * {@code false} if the key already existed (cooldown still active).</p>
     *
     * <p>The exception message reports the <em>full</em> cooldown window, not
     * the actual remaining time, because Redis does not expose the remaining
     * TTL through the {@code SET NX} command. If precise remaining time is
     * required (e.g. for a {@code Retry-After} header), an additional
     * {@code TTL} call would be needed after the rejection; that trade-off
     * has not been made here to keep the operation to a single round-trip.</p>
     *
     * <p>The {@link Boolean} returned by {@code setIfAbsent} is compared with
     * {@link Boolean#TRUE} rather than unboxed, because the Spring Data Redis
     * contract allows {@code null} (e.g. when the connection is in pipeline
     * mode or the command is not supported). A {@code null} result is treated
     * as a failed acquisition, which is the conservative choice.</p>
     */
    @Override
    public void acquireOrThrow(UUID emailId) {
        Boolean acquired = redis.opsForValue()
                .setIfAbsent(KEY_PREFIX + emailId, COOLDOWN_VALUE, COOLDOWN);

        if (!Boolean.TRUE.equals(acquired)) {
            throw new VerificationResendTooSoonException(COOLDOWN.toSeconds());
        }
    }
}