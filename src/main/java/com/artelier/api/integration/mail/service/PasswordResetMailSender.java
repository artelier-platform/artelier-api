package com.artelier.api.integration.mail.service;

import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;

/**
 * Contract for sending password-reset emails.
 */
public interface PasswordResetMailSender {

    /**
     * Sends a password-reset email to the specified recipient.
     *
     * @param to the recipient's email address
     * @param token the signed password-reset JWT
     * @return the response returned by Brevo
     */
    CreateSmtpEmail sendPasswordReset(String to, String token);
}