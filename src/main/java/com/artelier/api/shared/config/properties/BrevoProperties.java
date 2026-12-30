package com.artelier.api.shared.config.properties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for Brevo (transactional email) properties under the
 * {@code brevo} namespace.
 *
 * <p>Encapsulates the API credentials, the default sender identity and the
 * identifiers of the transactional templates used by the application.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * brevo.base-url=<a href="https://api.brevo.com">...</a>
 * brevo.api.key=change-me
 * brevo.sender.name=Artelier Cajica
 * brevo.sender.email=no-reply@example.com
 * brevo.templates.auth-verification=1
 * </pre>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "brevo")
public class BrevoProperties {

    /**
     * Base URL of the Brevo REST API.
     */
    @NotBlank
    private String baseUrl = "https://api.brevo.com";

    /**
     * API key used for authenticating against Brevo. Provided through the
     * {@code BREVO_API_KEY} environment variable.
     */
    @NotBlank
    private String apiKey;

    /**
     * Default sender identity used for transactional emails.
     */
    @Valid
    private Sender sender = new Sender();

    /**
     * Identifiers of the transactional templates used by the application.
     */
    @Valid
    private Templates templates = new Templates();

    /**
     * Display name and email address that appear as the sender of every
     * transactional email.
     */
    @Getter
    @Setter
    public static class Sender {

        @NotBlank
        private String name;

        @NotBlank
        @Email
        private String email;
    }

    /**
     * Template identifiers used to render transactional emails.
     */
    @Getter
    @Setter
    public static class Templates {

        /**
         * Template used for authentication and account verification emails.
         */
        @NotNull
        private Long authVerification;

        /**
         * Template used for password-reset emails.
         */
        @NotNull
        private Long authPasswordReset;
    }
}