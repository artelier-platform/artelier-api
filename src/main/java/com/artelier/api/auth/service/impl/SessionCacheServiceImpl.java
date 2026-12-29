package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.shared.config.properties.JwtProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * Redis-backed implementation of {@link SessionCacheService} using
 * {@link StringRedisTemplate} to store session-to-user ownership mappings.
 *
 * <p>Each cached entry maps {@code session:<sessionId>} to the owning user's
 * UUID using a TTL derived from {@link JwtProperties#getAccessExpirationMinutes()}.
 * All Redis operations catch {@link DataAccessException} so transient outages
 * degrade safely, with PostgreSQL remaining the authoritative source of truth.</p>
 *
 * @see SessionCacheService
 * @see JwtProperties
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionCacheServiceImpl implements SessionCacheService {

    /**
     * Key prefix applied to cached session entries in Redis.
     */
    private static final String PREFIX = "session:";

    /**
     * Redis template used for reading, writing, and deleting session mappings.
     */
    private final StringRedisTemplate redis;

    /**
     * JWT configuration properties providing the access token lifetime used as
     * the cache TTL.
     */
    private final JwtProperties properties;

    /**
     * {@inheritDoc}
     *
     * <p>Compares the stored user ID against {@code userId}. Returns
     * {@code false} on a cache miss, ownership mismatch, or Redis
     * {@link DataAccessException}, allowing callers to fall back to
     * PostgreSQL.</p>
     */
    @Override
    public boolean isValid(UUID sessionId, UUID userId) {
        try {
            return userId.toString().equals(redis.opsForValue().get(PREFIX + sessionId));
        } catch (DataAccessException e) {
            log.warn("Redis unavailable, falling back to Postgres", e);
            return false;
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Stores {@code userId} under {@code PREFIX + sessionId} with a TTL of
     * {@link JwtProperties#getAccessExpirationMinutes()} minutes. Failures to
     * contact Redis are logged and ignored.</p>
     */
    @Override
    public void put(UUID sessionId, UUID userId) {
        try {
            redis.opsForValue().set(
                    PREFIX + sessionId,
                    userId.toString(),
                    Duration.ofMinutes(properties.getAccessExpirationMinutes()));
        } catch (DataAccessException e) {
            log.warn("Could not cache session", e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Deletes the cached session entry from Redis. If Redis is unavailable,
     * the error is logged and the stale entry may remain until its TTL
     * expires.</p>
     */
    @Override
    public void evict(UUID sessionId) {
        try {
            redis.delete(PREFIX + sessionId);
        } catch (DataAccessException e) {
            // The stale key may stay valid until its TTL expires
            log.error("Could not evict session from cache", e);
        }
    }
}