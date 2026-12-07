package com.artelier.api.shared.config.properties;

import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Strongly-typed binding for CORS properties under the {@code cors} namespace.
 *
 * <p>Holds the list of allowed origins that the HTTP security layer must accept.
 * The property is provided as a comma-separated string in
 * {@code application.properties} and bound here as an immutable list.</p>
 *
 * <p>Example property:</p>
 * <pre>
 * cors.allowed-origins=<a href="http://localhost:3000,http://localhost:5173">...</a>
 * </pre>
 */
@SuppressWarnings("unused")
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "cors")
public class CorsProperties {

    /**
     * Origins allowed by the CORS filter. Wildcards are intentionally not
     * supported; each entry must be a full origin (scheme + host + optional
     * port) without a trailing slash.
     */
    @NotEmpty
    private List<String> allowedOrigins;
}