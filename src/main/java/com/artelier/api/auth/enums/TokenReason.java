package com.artelier.api.auth.enums;

/**
 * Represents the reason why a token was created, indicating its intended purpose.
 *
 * <p>This enum is used to classify tokens by their origin and usage context,
 * allowing the system to validate that a token is being used for the purpose
 * it was originally issued for.</p>
 *
 * <p>Example usages:</p>
 * <ul>
 *     <li>{@link #ACCESS} — token used to authorize access to protected resources.</li>
 *     <li>{@link #REFRESH} — token used to obtain a new access token.</li>
 *     <li>{@link #EMAIL_VERIFICATION} — token used to verify a user's email address.</li>
 *     <li>{@link #PASSWORD_RESET} — token used to authorize a password reset flow.</li>
 * </ul>
 *
 * @since 1.0
 */
public enum TokenReason {

    /**
     * Token issued for accessing protected resources.
     *
     * <p>Typically a short-lived token that grants the bearer permission to
     * call secured endpoints or perform authorized operations.</p>
     */
    ACCESS,

    /**
     * Token issued for refreshing an existing session.
     *
     * <p>Typically a long-lived token used to obtain a new {@link #ACCESS} token
     * without requiring the user to authenticate again.</p>
     */
    REFRESH,

    /**
     * Token issued for verifying a user's email address.
     *
     * <p>Sent to the user (usually via email) to confirm ownership of the
     * email address and activate the account or verify the contact detail.</p>
     */
    EMAIL_VERIFICATION,

    /**
     * Token issued for resetting a user's password.
     *
     * <p>Typically a single-use, short-lived token sent out-of-band (such as via
     * email) to verify password recovery requests before applying a new credential.</p>
     */
    PASSWORD_RESET
}