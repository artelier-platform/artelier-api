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
 * and one independent lifetime per token purpose: access tokens, refresh tokens,
 * and email-verification tokens. Each purpose has its own TTL because they serve
 * different security trade-offs: access tokens are short-lived to limit exposure,
 * refresh tokens are long-lived to avoid forcing re-login, and email-verification
 * tokens are short-lived to limit the window in which a leaked link can be used.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * jwt.secret=change-me
 * jwt.key.id=v1
 * jwt.access-expiration-minutes=15
 * jwt.refresh-expiration-days=7
 * jwt.verification-expiration-hours=24
 * </pre>
 *
 * <p>All durations are expressed in human-friendly units (minutes, days, hours)
 * and converted to milliseconds by the corresponding getter, so that callers
 * always consume a single canonical unit ({@code long} milliseconds) regardless
 * of how the value was configured.</p>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    /**
     * Issuer identifier embedded in issued tokens and used as base URL
     * when building absolute links (e.g. email verification links).
     *
     * <p>Expected to be an absolute URL with no trailing slash (e.g.
     * {@code https://app.artelier.com}). The verification link is built
     * by concatenating this value with {@link AppProperties.Mail#getVerificationPath()}
     * without inserting a separator, so a trailing slash here would
     * produce a double slash in the resulting URL. No validation enforces
     * this convention; it is documented because it is easy to break
     * silently.</p>
     */
    @NotBlank
    private String issuer;

    /**
     * Symmetric secret used to sign and verify JWTs. Must be kept out of source
     * control and provided via environment variables in every environment.
     *
     * <p>Must be at least 32 bytes (256 bits) long when encoded as UTF-8, as
     * required by the underlying HMAC-SHA algorithm.</p>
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
     * Access-token lifetime expressed in minutes.
     *
     * <p>Access tokens should be short-lived (typically 5–30 minutes) because
     * they are sent on every request and cannot be revoked before expiry without
     * a server-side blocklist. A short TTL limits the blast radius of a leaked
     * token.</p>
     *
     * <p>Defaults to 15 minutes.</p>
     */
    @Positive
    private long accessExpirationMinutes = 15;

    /**
     * Refresh-token lifetime expressed in days.
     *
     * <p>Refresh tokens are long-lived (typically 7–30 days) to let users stay
     * signed in without re-authenticating. They are only sent to the refresh
     * endpoint, so the exposure window is smaller than for access tokens.</p>
     *
     * <p>Defaults to 7 days.</p>
     */
    @Positive
    private int refreshExpirationDays = 7;

    /**
     * Email-verification-token lifetime expressed in hours.
     *
     * <p>Verification tokens should be short-lived (typically 1–48 hours) to
     * limit the window in which a leaked verification link can be used to
     * activate an email address.</p>
     *
     * <p>Defaults to 24 hours.</p>
     */
    @Positive
    private int verificationExpirationHours = 24;

    /**
     * Password-reset-token lifetime expressed in minutes.
     *
     * <p>Password-reset tokens should have a short lifetime
     * (typically 10–30 minutes) to limit the window in which
     * a leaked recovery link can be used.</p>
     *
     * <p>Defaults to 15 minutes.</p>
     */
    @Positive
    private int passwordResetExpirationMinutes = 15;

    /**
     * Returns the access-token lifetime in milliseconds.
     *
     * <p>Converts {@link #accessExpirationMinutes} to milliseconds so that all
     * callers consume a single canonical unit.</p>
     *
     * @return the access-token lifetime in milliseconds
     */
    public long getAccessExpirationMs() {
        return accessExpirationMinutes * 60_000L;
    }

    /**
     * Returns the refresh-token lifetime in milliseconds.
     *
     * <p>Converts {@link #refreshExpirationDays} to milliseconds so that all
     * callers consume a single canonical unit.</p>
     *
     * @return the refresh-token lifetime in milliseconds
     */
    public long getRefreshExpirationMs() {
        return refreshExpirationDays * 24L * 60L * 60L * 1_000L;
    }

    /**
     * Returns the email-verification-token lifetime in milliseconds.
     *
     * <p>Converts {@link #verificationExpirationHours} to milliseconds so that all
     * callers consume a single canonical unit.</p>
     *
     * @return the email-verification-token lifetime in milliseconds
     */
    public long getVerificationExpirationMs() {
        return verificationExpirationHours * 60L * 60L * 1_000L;
    }

    /**
     * Returns the password-reset-token lifetime in milliseconds.
     *
     * @return the password-reset-token lifetime in milliseconds
     */
    public long getPasswordResetExpirationMs() {
        return passwordResetExpirationMinutes * 60_000L;
    }
}