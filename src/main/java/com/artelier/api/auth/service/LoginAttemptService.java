package com.artelier.api.auth.service;

/**
 * Defines operations for tracking and querying login attempts per key
 * (for example, a user identifier or client IP).
 */
@SuppressWarnings("unused")
public interface LoginAttemptService {

    /**
     * Resets the attempt counter or rate limit associated with the given key.
     *
     * @param key user or resource identifier to reset
     */
    void reset(String key);

    /**
     * Attempts to consume one allowed attempt for the given key.
     *
     * @param key user or resource identifier
     * @return {@code true} if the attempt was allowed; {@code false} if the
     * available limit has been exhausted
     */
    boolean tryConsume(String key);

    /**
     * Returns the number of attempts currently available for the given key.
     *
     * @param key user or resource identifier
     * @return remaining tokens or attempts
     */
    long getAvailableTokens(String key);
}