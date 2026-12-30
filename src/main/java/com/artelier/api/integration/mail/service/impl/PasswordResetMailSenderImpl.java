package com.artelier.api.integration.mail.service.impl;

import com.artelier.api.integration.mail.dto.request.SendSmtpEmail;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailSender;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailTo;
import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;
import com.artelier.api.integration.mail.exception.EmailDeliveryException;
import com.artelier.api.integration.mail.service.BrevoService;
import com.artelier.api.integration.mail.service.PasswordResetMailSender;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.BrevoProperties;
import com.artelier.api.user.exception.UserEmailNotFoundException;
import com.artelier.api.user.repository.UserEmailRepository;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link PasswordResetMailSender} responsible for
 * constructing and dispatching password-reset emails via the Brevo API.
 *
 * <p>Retrieves recipient details, builds the password-reset link using
 * application configuration, and populates the transactional email
 * template with dynamic parameters.</p>
 *
 * <p>Configuration is sourced from {@link AppProperties} and
 * {@link BrevoProperties}.</p>
 *
 * <p>Transport-level failures from Brevo are wrapped in
 * {@link EmailDeliveryException}.</p>
 */
@Service
@RequiredArgsConstructor
public class PasswordResetMailSenderImpl implements PasswordResetMailSender {

    private final BrevoService brevoService;
    private final UserEmailRepository userEmailRepository;
    private final AppProperties app;
    private final BrevoProperties brevo;

    /**
     * {@inheritDoc}
     *
     * <p>Resolves the recipient's username, builds the password-reset link,
     * and submits the transactional email to Brevo.</p>
     *
     * @throws UserEmailNotFoundException if no user email record exists
     *                                    for the specified address
     * @throws EmailDeliveryException if the Brevo API call fails
     */
    @Override
    public CreateSmtpEmail sendPasswordReset(String to, String token) {
        String resetLink = buildPasswordResetLink(token);

        String username = userEmailRepository.findByEmail(to)
                .map(userEmail -> userEmail.getUser().getUsername())
                .orElseThrow(() -> UserEmailNotFoundException.byAddress(to));

        SendSmtpEmailSender sender = SendSmtpEmailSender.builder()
                .name(brevo.getSender().getName())
                .email(brevo.getSender().getEmail())
                .build();

        List<SendSmtpEmailTo> recipients = List.of(
                SendSmtpEmailTo.builder()
                        .email(to)
                        .name(username)
                        .build()
        );

        Map<String, Object> templateParams = Map.of(
                "USER_NAME", username,
                "PASSWORD_RESET_LINK", resetLink
        );

        SendSmtpEmail sendSmtpEmail = SendSmtpEmail.builder()
                .sender(sender)
                .to(recipients)
                .templateId(brevo.getTemplates().getAuthPasswordReset())
                .params(templateParams)
                .build();

        try {
            return brevoService.sendTransacEmail(sendSmtpEmail);
        } catch (FeignException e) {
            throw EmailDeliveryException.of(e);
        }
    }

    /**
     * Builds the password-reset URL using the configured frontend URL
     * and password-reset path.
     *
     * <p>The resulting URL has the form
     * {@code <frontendUrl><passwordResetPath>?token=<token>}.</p>
     *
     * @param token the signed password-reset JWT
     * @return the fully qualified password-reset URL
     */
    private String buildPasswordResetLink(String token) {
        return app.getMail().getFrontendUrl()
                + app.getMail().getPasswordResetPath()
                + "?token=" + token;
    }
}