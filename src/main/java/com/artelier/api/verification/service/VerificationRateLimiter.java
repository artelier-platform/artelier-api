package com.artelier.api.verification.service;

import java.time.Duration;
import java.util.UUID;

/**
 * Rate-limiting contract governing how frequently verification emails may be resent
 * for a given email record.
 */
public interface VerificationRateLimiter {

    /**
     * Minimum cooldown interval required between consecutive verification email requests
     * for the same email record.
     */
    Duration COOLDOWN = Duration.ofSeconds(60);

    /**
     * Cache or store key prefix used to namespace verification resend rate-limit entries.
     */
    String KEY_PREFIX = "verification:resend:";

    /**
     * Marker value stored under the rate-limit key while the cooldown is active.
     */
    String COOLDOWN_VALUE = "1";

    Duration getRemainingCooldown(UUID emailId);

    /**
     * Attempts to acquire permission to send a verification email for {@code emailId},
     * activating the {@link #COOLDOWN} period if allowed.
     *
     * @param emailId unique identifier of the target email record
     * @return {@code true} if the request is permitted and a cooldown slot was acquired;
     *         {@code false} if a cooldown is already active
     */
    boolean tryAcquireOrThrow(UUID emailId);
}