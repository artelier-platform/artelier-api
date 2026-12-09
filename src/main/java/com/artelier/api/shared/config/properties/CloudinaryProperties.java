package com.artelier.api.shared.config.properties;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for Cloudinary (media storage) properties under the
 * {@code cloudinary} namespace.
 *
 * <p>Holds the credentials required by the Cloudinary SDK and the default
 * account identifier used when building upload URLs.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * cloudinary.cloud-name=my-cloud
 * cloudinary.api-key=change-me
 * cloudinary.api-secret=change-me
 * </pre>
 */
@SuppressWarnings("unused")
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "cloudinary")
public class CloudinaryProperties {

    @NotBlank
    private String cloudName;

    @NotBlank
    private String apiKey;

    @NotBlank
    private String apiSecret;
}