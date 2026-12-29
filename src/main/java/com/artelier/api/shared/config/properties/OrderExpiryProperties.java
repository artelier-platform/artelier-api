package com.artelier.api.shared.config.properties;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Strongly-typed configuration properties for order expiration under the
 * {@code orders.expiry} namespace.
 *
 * <p>Example configuration:</p>
 * <pre>
 * orders.expiry.ttl=24h
 * </pre>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "orders.expiry")
public class OrderExpiryProperties {

    /**
     * Time-to-live before a pending order is eligible for automatic
     * cancellation; defaults to 24 hours.
     */
    @NotNull
    private Duration ttl = Duration.ofHours(24);
}