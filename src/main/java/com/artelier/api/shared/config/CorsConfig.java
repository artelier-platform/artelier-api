package com.artelier.api.shared.config;

import com.artelier.api.shared.config.properties.CorsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Configures the CORS policy applied to all HTTP endpoints.
 *
 * <p>Allowed origins are sourced from {@link CorsProperties} as a strongly-typed
 * list, which means the previous comma-splitting logic is no longer required.</p>
 *
 * <p><strong>Scope.</strong> A single {@link CorsConfigurationSource} bean is
 * registered here and is picked up by the Spring Security filter chain (via
 * {@code http.cors(Customizer.withDefaults())} or equivalent) as well as by
 * Spring MVC's {@code CorsFilter}. Registering it at {@code /**} means every
 * endpoint shares the same policy; if an endpoint ever needs a different policy
 * (e.g. a wider set of origins for a public webhook), register a more specific
 * pattern <em>before</em> the catch-all in {@link #corsConfigurationSource()},
 * since {@link UrlBasedCorsConfigurationSource} resolves patterns in order.</p>
 *
 * <p><strong>Security note on credentials.</strong> {@code allowCredentials} is
 * enabled, which is required for cookie-based sessions and for any flow where
 * the browser must send the {@code Authorization} header on cross-origin
 * requests. The CORS spec forbids combining {@code allowCredentials = true} with
 * a wildcard {@code *} origin; that is why the configuration uses
 * {@link CorsConfiguration#setAllowedOriginPatterns(List)} (which accepts
 * patterns such as {@code https://*.example.com}) instead of
 * {@link CorsConfiguration#setAllowedOrigins(List)}. The configured origins must
 * therefore be explicit or pattern-based, never the literal {@code *}.</p>
 *
 * <p><strong>Origin normalization.</strong> Each configured origin is trimmed
 * and blank entries are dropped before being applied, so a trailing space or an
 * empty line in {@code application.yml} does not silently break CORS matching.</p>
 *
 * @see CorsProperties
 * @see CorsConfiguration
 * @see UrlBasedCorsConfigurationSource
 */
@Configuration
@RequiredArgsConstructor
public class CorsConfig {

    /**
     * Strongly-typed CORS settings (allowed origins, and potentially other
     * knobs in the future).
     */
    private final CorsProperties cors;

    /**
     * Builds the application-wide {@link CorsConfigurationSource}.
     *
     * <p>Policy summary:</p>
     * <ul>
     *   <li><strong>Origins</strong>: those listed in
     *       {@link CorsProperties#getAllowedOrigins()}, trimmed and with blanks
     *       removed. Registered as <em>origin patterns</em> so that subdomain
     *       wildcards (e.g. {@code https://*.example.com}) are supported, and to
     *       stay compatible with {@code allowCredentials = true}.</li>
     *   <li><strong>Methods</strong>: the standard CRUD set plus
     *       {@code OPTIONS} (needed for preflight).</li>
     *   <li><strong>Headers</strong>: any ({@code *}). This includes
     *       {@code Authorization}, {@code Content-Type}, and custom headers; the
     *       actual authorization is enforced by Spring Security, not by CORS.</li>
     *   <li><strong>Credentials</strong>: allowed, so the browser may send
     *       cookies and the {@code Authorization} header on cross-origin
     *       requests.</li>
     *   <li><strong>Preflight cache</strong>: {@code 3600} seconds (1 hour), to
     *       reduce the number of {@code OPTIONS} round-trips. The browser caps
     *       this at its own maximum; the value here is a hint.</li>
     *   <li><strong>Scope</strong>: every path ({@code /**}).</li>
     * </ul>
     *
     * <p>The returned source is stateless after construction and safe to share
     * across threads.</p>
     *
     * @return the configured {@link CorsConfigurationSource}; never {@code null}
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        List<String> origins = cors.getAllowedOrigins().stream()
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();

        configuration.setAllowedOriginPatterns(origins);

        configuration.setAllowedMethods(List.of(
                "GET",
                "POST",
                "PUT",
                "DELETE",
                "PATCH",
                "OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of("*"));

        configuration.setAllowCredentials(true);

        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }
}