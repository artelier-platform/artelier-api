package com.artelier.api.auth.service.impl;

import com.artelier.api.shared.config.properties.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SessionCacheServiceImplTest {

    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> values;

    private SessionCacheServiceImpl service;

    private final UUID sessionId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final String key = "session:" + sessionId;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setAccessExpirationMinutes(15);
        service = new SessionCacheServiceImpl(redis, properties);
    }

    @Test
    void shouldBeValidWhenCachedForTheSameUser() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(key)).thenReturn(userId.toString());

        assertTrue(service.isValid(sessionId, userId));
    }

    @Test
    void shouldNotBeValidOnCacheMiss() {
        when(redis.opsForValue()).thenReturn(values);

        assertFalse(service.isValid(sessionId, userId));
    }

    @Test
    void shouldNotBeValidForAnotherUser() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(key)).thenReturn(UUID.randomUUID().toString());

        assertFalse(service.isValid(sessionId, userId));
    }

    @Test
    void shouldCacheWithAccessTokenTtl() {
        when(redis.opsForValue()).thenReturn(values);

        service.put(sessionId, userId);

        verify(values).set(key, userId.toString(), Duration.ofMinutes(15));
    }

    @Test
    void shouldDeleteKeyOnEvict() {
        service.evict(sessionId);

        verify(redis).delete(key);
    }

    @Test
    void shouldReturnFalseWhenRedisIsDown() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));

        assertFalse(service.isValid(sessionId, userId));
    }

    @Test
    void shouldNotFailOnPutWhenRedisIsDown() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));

        assertDoesNotThrow(() -> service.put(sessionId, userId));
    }

    @Test
    void shouldNotFailOnEvictWhenRedisIsDown() {
        when(redis.delete(key)).thenThrow(new RedisConnectionFailureException("down"));

        assertDoesNotThrow(() -> service.evict(sessionId));
    }
}