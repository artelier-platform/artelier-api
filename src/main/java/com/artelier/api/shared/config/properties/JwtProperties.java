package com.artelier.api.shared.config.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for JWT signing and lifecycle properties under the
 * {@code jwt} namespace.
 *
 * <p>Covers the symmetric signing secret, the key identifier used for rotation,
 * the access-token lifetime and the refresh-token lifetime.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * jwt.secret=change-me
 * jwt.key.id=v1
 * jwt.expiration-ms=900000
 * jwt.refresh-expiration-days=7
 * </pre>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    /**
     * Symmetric secret used to sign and verify JWTs. Must be kept out of source
     * control and provided via environment variables in every environment.
     */
    @NotBlank
    private String secret;

    /**
     * Identifier of the signing key. Useful for key rotation and for rejecting
     * tokens signed with an outdated key.
     */
    @NotBlank
    private String keyId;

    /**
     * Access-token lifetime in milliseconds.
     */
    @Positive
    private long expirationMs = 900_000L;

    /**
     * Refresh-token lifetime expressed in days.
     */
    @Positive
    private int refreshExpirationDays = 7;
}