package com.artelier.api.integration.mail.service;

import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;

/**
 * Service contract for sending email verification notifications and tokens to
 * users during registration or email update workflows.
 *
 * @see com.artelier.api.integration.mail.service.impl.VerificationMailSenderImpl
 */
public interface VerificationMailSender {

    /**
     * Sends an email verification message containing the specified verification
     * token to the recipient's email address.
     *
     * @param to    the recipient's email address; must not be {@code null}
     * @param token the secure verification token to be included in the email;
     *              must not be {@code null}
     * @return a {@link CreateSmtpEmail} response object containing details of
     *         the sent transaction
     */
    CreateSmtpEmail sendEmailVerification(String to, String token);
}