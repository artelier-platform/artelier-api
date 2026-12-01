package com.artelier.api.shared.config.properties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for application-level properties under the {@code app}
 * namespace.
 *
 * <p>Groups general application metadata together with the sub-namespaces that are
 * strictly bound to the application context, such as JWT issuer configuration and
 * the mail verification link.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * app.jwt.issuer=https://api.example.com
 * app.mail.verification-path=/user/emails/verify
 * </pre>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    @Valid
    private Jwt jwt = new Jwt();

    @Valid
    private Mail mail = new Mail();

    /**
     * JWT-related properties that belong to the application rather than the
     * signing/verification core (secret, key id, expirations).
     */
    @Getter
    @Setter
    public static class Jwt {

        /**
         * Issuer identifier embedded in issued tokens and used as base URL when
         * building absolute links (e.g. email verification links).
         */
        @NotBlank
        private String issuer;
    }

    /**
     * Mail-related properties that describe how the application exposes the
     * email flows to end users.
     */
    @Getter
    @Setter
    public static class Mail {

        /**
         * Path appended to the application issuer to build the email verification
         * link. Must start with a slash and must not contain the query string.
         */
        @NotBlank
        private String verificationPath = "/user/emails/verify";
    }
}