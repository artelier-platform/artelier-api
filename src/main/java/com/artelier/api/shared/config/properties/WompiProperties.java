package com.artelier.api.shared.config.properties;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for Wompi (payment gateway) properties under the
 * {@code wompi} namespace.
 *
 * <p>Encapsulates every credential and endpoint required to interact with the
 * Wompi sandbox or production API: public/private keys, event integrity secret,
 * base URL and the redirect URL used after a payment is completed.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * wompi.base-url=<a href="https://sandbox.wompi.co/v1">...</a>
 * wompi.public-key=pub_test_xxx
 * wompi.private-key=priv_test_xxx
 * wompi.events-key=test_events_xxx
 * wompi.integrity-secret=test_integrity_xxx
 * wompi.redirect-url=<a href="https://example.com/payment/result">...</a>
 * </pre>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "wompi")
public class WompiProperties {

    @NotBlank
    private String baseUrl;

    @NotBlank
    private String publicKey;

    @NotBlank
    private String privateKey;

    @NotBlank
    private String eventsKey;

    @NotBlank
    private String integritySecret;

    @NotBlank
    private String redirectUrl;
}