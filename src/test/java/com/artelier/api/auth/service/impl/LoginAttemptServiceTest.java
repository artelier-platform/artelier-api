package com.artelier.api.auth.service.impl;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {

    @Mock private ProxyManager<String> proxyManager;

    private LoginAttemptServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LoginAttemptServiceImpl(proxyManager);
    }

    /** Redis is down: the local Caffeine buckets must enforce the same limit. */
    @Nested
    class WhenRedisIsDown {

        @BeforeEach
        void redisDown() {
            // lenient: reset() never calls builder()
            lenient().when(proxyManager.builder()).thenThrow(new RuntimeException("down"));
        }

        @Test
        void shouldAllowFiveAttemptsAndBlockTheSixth() {
            for (int i = 0; i < 5; i++) {
                assertTrue(service.tryConsume("test@example.com"));
            }

            assertFalse(service.tryConsume("test@example.com"));
        }

        @Test
        void shouldReturnRemainingTokens() {
            service.tryConsume("test@example.com");

            assertEquals(4, service.getAvailableTokens("test@example.com"));
        }

        @Test
        void shouldKeepAttemptsIndependentBetweenUsers() {
            for (int i = 0; i < 5; i++) {
                service.tryConsume("first@example.com");
            }

            assertTrue(service.tryConsume("second@example.com"));
        }

        @Test
        void shouldResetLocalAttemptsEvenIfRemoteRemovalFails() {
            doThrow(new RuntimeException("down")).when(proxyManager).removeProxy(anyString());
            for (int i = 0; i < 5; i++) {
                service.tryConsume("test@example.com");
            }

            service.reset("test@example.com");

            assertTrue(service.tryConsume("test@example.com"));
        }
    }

    /** Redis is up: the service must delegate to the distributed bucket. */
    @Nested
    class WhenRedisIsUp {

        @Mock private RemoteBucketBuilder<String> builder;
        @Mock private BucketProxy bucket;

        private void givenRemoteBucket() {
            when(proxyManager.builder()).thenReturn(builder);
            when(builder.build(eq("login-attempts:test@example.com"),
                    ArgumentMatchers.<Supplier<BucketConfiguration>>any())).thenReturn(bucket);
        }

        @Test
        void shouldConsumeFromRemoteBucketUsingNormalizedKey() {
            givenRemoteBucket();
            when(bucket.tryConsume(1)).thenReturn(false);

            assertFalse(service.tryConsume("  Test@Example.com "));
        }

        @Test
        void shouldReadTokensFromRemoteBucket() {
            givenRemoteBucket();
            when(bucket.getAvailableTokens()).thenReturn(3L);

            assertEquals(3, service.getAvailableTokens("test@example.com"));
        }

        @Test
        void shouldRemoveRemoteBucketOnReset() {
            service.reset(" TEST@example.com");

            verify(proxyManager).removeProxy("login-attempts:test@example.com");
        }
    }
}