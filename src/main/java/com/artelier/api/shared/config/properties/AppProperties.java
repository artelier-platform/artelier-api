package com.artelier.api.shared.config.properties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for application-level properties under the {@code app}
 * namespace.
 *
 * <p>Groups general application metadata together with the sub-namespaces that
 * are strictly bound to the application context, such as JWT issuer
 * configuration and the mail verification link.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * app.jwt.issuer=<a href="https://api.example.com">...</a>
 * app.mail.verification-path=/user/emails/verify
 * app.mail.verification-expiration-ms=86400000
 * </pre>
 *
 * <h2>Validation</h2>
 * <p>This class is annotated with {@link Validated}, so Jakarta Bean
 * Validation constraints are enforced at startup when the properties are
 * bound. A missing or invalid value (e.g. blank {@code app.jwt.issuer})
 * causes the application context to fail to start, rather than surfacing as
 * a runtime error on the first request that needs the property. The
 * {@link Valid @Valid} annotations on the nested {@link Jwt} and {@link Mail}
 * fields are what make the nested constraints run; without them, only the
 * nested object's own presence would be validated, not its fields.</p>
 *
 * <h2>Relationship with other components</h2>
 * <p>These properties are consumed by {@code VerificationMailSenderImpl} to
 * build the verification link and to determine the token lifetime. Changing
 * {@code app.jwt.issuer} or {@code app.mail.verification-path} changes the
 * link embedded in every verification email, so any change should be
 * coordinated with the frontend route that handles the link.</p>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /**
     * JWT-related application properties.
     */
    @Valid
    private Jwt jwt = new Jwt();

    /**
     * Mail-related application properties.
     */
    @Valid
    private Mail mail = new Mail();

    /**
     * JWT-related properties that belong to the application rather than the
     * signing/verification core (secret, key id, expirations).
     *
     * <p>Only the issuer lives here because it is the only JWT value that is
     * also used outside the JWT flow (to build absolute links). The signing
     * secret and token expirations are intentionally kept in a separate
     * {@code JwtProperties} class to avoid coupling link-building code to
     * cryptographic configuration.</p>
     */
    @Getter
    @Setter
    public static class Jwt {

        /**
         * Issuer identifier embedded in issued tokens and used as base URL
         * when building absolute links (e.g. email verification links).
         *
         * <p>Expected to be an absolute URL with no trailing slash (e.g.
         * {@code https://app.artelier.com}). The verification link is built
         * by concatenating this value with {@link Mail#getVerificationPath()}
         * without inserting a separator, so a trailing slash here would
         * produce a double slash in the resulting URL. No validation enforces
         * this convention; it is documented because it is easy to break
         * silently.</p>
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
         * Path appended to the application issuer to build the email
         * verification link. Must start with a slash and must not contain the
         * query string.
         *
         * <p>The token is appended by
         * {@code VerificationMailSenderImpl.buildVerificationLink} as
         * {@code ?token=<token>}, so this path must not already contain a
         * {@code ?} or a fragment. Defaults to {@code /user/emails/verify}.</p>
         */
        @NotBlank
        private String verificationPath = "/user/emails/verify";

        /**
         * Lifetime, in milliseconds, of the email verification token embedded
         * in the verification link. Independent from the access-token lifetime
         * so that delayed or retried deliveries still produce a usable link.
         * Defaults to 24 hours.
         *
         * <p>Must be strictly positive. A value of zero or negative would
         * make every verification link expire immediately, so the
         * {@link Positive} constraint rejects it at startup rather than
         * producing a confusing runtime failure when the first user clicks a
         * dead link.</p>
         */
        @Positive
        private long verificationExpirationMs = 86_400_000L;
    }
}