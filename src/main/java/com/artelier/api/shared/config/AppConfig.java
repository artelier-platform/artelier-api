package com.artelier.api.shared.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Core application configuration.
 *
 * <p>Registers the shared infrastructure beans used across the application:</p>
 * <ul>
 *   <li>{@link PasswordEncoder} — the password hashing strategy used by the
 *       authentication layer (registration, login, password change).</li>
 *   <li>{@link EnableCaching} — enables Spring's annotation-driven cache
 *       abstraction ({@code @Cacheable}, {@code @CacheEvict}, etc.). The actual
 *       cache provider (Caffeine, Redis, …) is configured elsewhere; this
 *       annotation only turns the proxying on.</li>
 * </ul>
 *
 * <p>This class deliberately stays small: it holds only beans that have no
 * natural home in a more specific configuration class. Domain-specific
 * configuration (JWT, mail, storage, security chains) lives in dedicated
 * {@code @Configuration} classes.</p>
 */
@EnableCaching
@Configuration
public class AppConfig {

    /**
     * Provides the application-wide {@link PasswordEncoder}.
     *
     * <p>Uses {@link BCryptPasswordEncoder} with its default strength (10), which
     * is a reasonable trade-off between security and login latency. BCrypt:</p>
     * <ul>
     *   <li>is a deliberately slow, salted KDF designed for passwords — the
     *       correct family of algorithm for credential storage (as opposed to
     *       fast hashes like SHA-256);</li>
     *   <li>embeds the salt and the cost factor in the produced hash, so hashes
     *       are self-describing and the cost can be raised later without breaking
     *       existing credentials (Spring Security's {@code DelegatingPasswordEncoder}
     *       pattern);</li>
     *   <li>produces a fixed-length string safe to store in a {@code VARCHAR}
     *       column (60 characters for the {@code $2a$} format).</li>
     * </ul>
     *
     * <p><strong>Do not replace with a fast hasher.</strong> The
     * {@link com.artelier.api.shared.util.Hasher} utility is intentionally
     * separate and must not be used for passwords; it produces fast, single-round
     * hashes suitable only for integrity checks and opaque identifiers.</p>
     *
     * <p>The bean is stateless and thread-safe; a single instance is shared
     * across the application context.</p>
     *
     * @return a {@link BCryptPasswordEncoder} with default strength; never
     *         {@code null}
     * @see com.artelier.api.shared.util.Hasher
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Application-wide Jackson 2 {@link ObjectMapper}.
     */
    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper();
    }
}