package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.service.LoginAttemptService;
import com.artelier.api.shared.util.StringNormalizer;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * In-memory implementation of {@link LoginAttemptService} backed by a Caffeine
 * cache and Bucket rate-limiting buckets.
 *
 * <p>Each normalized key gets a token bucket with a capacity of 5 attempts,
 * refilling 1 token every 5 minutes. Inactive entries expire after 30 minutes
 * of access, and the cache is bounded to 10,000 entries to prevent unbounded
 * memory growth.</p>
 *
 * @see LoginAttemptService
 */
@Service
public class LoginAttemptServiceImpl implements LoginAttemptService {

    /**
     * Cache mapping normalized attempt keys to their corresponding Bucket4j
     * rate-limiting buckets.
     */
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(30))
            .maximumSize(10_000)
            .build();

    /**
     * Creates a new Bucket4j {@link Bucket} configured with a maximum capacity
     * of 5 tokens and an interval refill of 1 token every 5 minutes.
     *
     * @return a configured token bucket instance
     */
    private Bucket newBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(5)
                .refillIntervally(1, Duration.ofMinutes(5))
                .build();

        return Bucket.builder().addLimit(limit).build();
    }

    /**
     * Retrieves an existing {@link Bucket} for the given key or creates and
     * caches a new one if absent.
     *
     * @param key raw key identifying the login target (such as a user ID,
     *            username, email, or IP)
     * @return the bucket associated with the normalized key
     */
    private Bucket getBucket(String key) {
        String normalizedKey = StringNormalizer.normalizeLowerTrim(key);
        return buckets.get(normalizedKey, ignored -> newBucket());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Normalizes {@code key} and resets the cached bucket if present,
     * without creating a new bucket when no entry exists.</p>
     */
    @Override
    public void reset(String key) {
        String normalizedKey = StringNormalizer.normalizeLowerTrim(key);
        Bucket bucket = buckets.getIfPresent(normalizedKey);

        if (bucket != null) {
            bucket.reset();
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Normalizes {@code key}, ensures a bucket exists, and attempts to
     * consume 1 token from it.</p>
     */
    @Override
    public boolean tryConsume(String key) {
        String normalizedKey = StringNormalizer.normalizeLowerTrim(key);
        return getBucket(normalizedKey).tryConsume(1);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Normalizes {@code key}, ensures a bucket exists, and returns its
     * current available token count.</p>
     */
    @Override
    public long getAvailableTokens(String key) {
        String normalizedKey = StringNormalizer.normalizeLowerTrim(key);
        return getBucket(normalizedKey).getAvailableTokens();
    }
}