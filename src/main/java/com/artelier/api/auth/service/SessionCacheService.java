package com.artelier.api.auth.service;

import java.util.UUID;

/**
 * Distributed cache abstraction for tracking active session validity per user,
 * backed by Redis with PostgreSQL acting as the authoritative source of truth.
 *
 * <p>Implementations are expected to fail safely on cache misses and Redis
 * outages so callers can fall back to database verification without breaking
 * authentication flows.</p>
 */
public interface SessionCacheService {

    /**
     * Checks whether the given session is currently cached as valid for the
     * specified user.
     *
     * @param sessionId unique identifier of the session to verify
     * @param userId    unique identifier of the user expected to own the session
     * @return {@code true} if the session is cached for this user; {@code false}
     *         on a cache miss or if Redis is unavailable
     */
    boolean isValid(UUID sessionId, UUID userId);

    /**
     * Stores the given session as valid for the specified user for the
     * configured access token lifetime.
     *
     * @param sessionId unique identifier of the session to cache
     * @param userId    unique identifier of the user who owns the session
     */
    void put(UUID sessionId, UUID userId);

    /**
     * Invalidates and removes the given session from the cache (for example,
     * upon revocation, rotation, or suspension).
     *
     * @param sessionId unique identifier of the session to evict
     */
    void evict(UUID sessionId);
}