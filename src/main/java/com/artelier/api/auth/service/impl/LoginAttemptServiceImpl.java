package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.service.LoginAttemptService;
import com.artelier.api.shared.util.StringNormalizer;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Distributed {@link LoginAttemptService} implementation backed by Bucket4j's
 * {@link ProxyManager} (typically Redis) with a bounded Caffeine local
 * fallback cache.
 *
 * <p>Each normalized key is rate-limited using a token bucket with a capacity
 * of 5 attempts and an interval refill of 1 token every 5 minutes. If Redis or
 * the distributed proxy is unavailable, operations gracefully degrade to an
 * in-memory Caffeine cache whose entries expire after 30 minutes of inactivity
 * and are capped at 10,000 entries.</p>
 *
 * @see LoginAttemptService
 */
@Service
public class LoginAttemptServiceImpl implements LoginAttemptService {

    /**
     * Key prefix applied to distributed rate-limit buckets.
     */
    private static final String PREFIX = "login-attempts:";

    /**
     * Distributed Bucket4j proxy manager used to resolve and manage remote
     * buckets.
     */
    private final ProxyManager<String> proxyManager;

    /**
     * Local fallback cache used only while the distributed store is unavailable.
     */
    private final Cache<String, Bucket> fallback = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(30))
            .maximumSize(10_000)
            .build();

    /**
     * Shared Bucket4j configuration applied when initializing remote buckets.
     */
    private final BucketConfiguration configuration = BucketConfiguration.builder()
            .addLimit(limit())
            .build();

    /**
     * Creates a new service instance with a lazily injected distributed
     * {@link ProxyManager}.
     *
     * @param proxyManager distributed bucket proxy manager; injected lazily to
     *                     avoid startup coupling with Redis initialization
     */
    public LoginAttemptServiceImpl(@Lazy ProxyManager<String> proxyManager) {
        this.proxyManager = proxyManager;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Normalizes {@code key} and attempts to consume 1 token from the
     * distributed bucket, falling back to a local Caffeine bucket on
     * {@link RuntimeException}.</p>
     */
    @Override
    public boolean tryConsume(String key) {
        String normalized = StringNormalizer.normalizeLowerTrim(key);
        try {
            return remoteBucket(normalized).tryConsume(1);
        } catch (RuntimeException e) {
            return localBucket(normalized).tryConsume(1);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Normalizes {@code key} and returns the remaining tokens from the
     * distributed bucket, falling back to a local Caffeine bucket on
     * {@link RuntimeException}.</p>
     */
    @Override
    public long getAvailableTokens(String key) {
        String normalized = StringNormalizer.normalizeLowerTrim(key);
        try {
            return remoteBucket(normalized).getAvailableTokens();
        } catch (RuntimeException e) {
            return localBucket(normalized).getAvailableTokens();
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Invalidates any local fallback entry for {@code key} and attempts to
     * remove the corresponding distributed proxy. Failures while talking to the
     * distributed store are ignored so the remote entry can expire naturally.</p>
     */
    @Override
    public void reset(String key) {
        String normalized = StringNormalizer.normalizeLowerTrim(key);
        fallback.invalidate(normalized);
        try {
            proxyManager.removeProxy(PREFIX + normalized);
        } catch (RuntimeException e) {
            // Redis is down: the remote key will expire on its own
        }
    }

    /**
     * Resolves or creates a distributed {@link Bucket} for the given normalized
     * key.
     *
     * @param key normalized login attempt key
     * @return distributed bucket proxy bound to {@code PREFIX + key}
     */
    private Bucket remoteBucket(String key) {
        return proxyManager.builder().build(PREFIX + key, () -> configuration);
    }

    /**
     * Resolves or creates a local fallback {@link Bucket} for the given
     * normalized key.
     *
     * @param key normalized login attempt key
     * @return in-memory fallback bucket
     */
    private Bucket localBucket(String key) {
        return fallback.get(key, ignored -> Bucket.builder().addLimit(limit()).build());
    }

    /**
     * Builds the shared rate-limit bandwidth policy: 5 tokens capacity,
     * refilling 1 token every 5 minutes.
     *
     * @return configured {@link Bandwidth} limit
     */
    private static Bandwidth limit() {
        return Bandwidth.builder()
                .capacity(5)
                .refillIntervally(1, Duration.ofMinutes(5))
                .build();
    }
}