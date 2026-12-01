package com.artelier.api.integration.mail.service.impl;

import com.artelier.api.integration.mail.dto.request.SendSmtpEmail;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailSender;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailTo;
import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;
import com.artelier.api.integration.mail.service.BrevoService;
import com.artelier.api.integration.mail.service.VerificationMailSender;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.BrevoProperties;
import com.artelier.api.user.exception.UserEmailNotFoundException;
import com.artelier.api.user.repository.UserEmailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link VerificationMailSender} responsible for constructing
 * and dispatching transactional email verification messages via the Brevo API.
 *
 * <p>Retrieves user details by email, formats verification links using the
 * application issuer and configured verification path, and populates Brevo
 * transactional templates with dynamic parameters.</p>
 *
 * <p>Configuration is sourced from {@link AppProperties} (issuer and
 * verification path) and {@link BrevoProperties} (sender identity and template
 * id).</p>
 */
@Service
@RequiredArgsConstructor
public class VerificationMailSenderImpl implements VerificationMailSender {

    private final BrevoService brevoService;
    private final UserEmailRepository userEmailRepository;
    private final AppProperties app;
    private final BrevoProperties brevo;

    /**
     * {@inheritDoc}
     *
     * @throws UserEmailNotFoundException if no user email record is found for
     *                                    the specified recipient address
     */
    @Override
    public CreateSmtpEmail sendEmailVerification(String to, String token) {
        String verificationLink = buildVerificationLink(token);

        SendSmtpEmailSender sender = SendSmtpEmailSender.builder()
                .name(brevo.getSender().getName())
                .email(brevo.getSender().getEmail())
                .build();

        String username = userEmailRepository.findByEmail(to)
                .map(userEmail -> userEmail.getUser().getUsername())
                .orElseThrow(() -> new UserEmailNotFoundException(to));

        List<SendSmtpEmailTo> recipients = List.of(
                SendSmtpEmailTo.builder()
                        .email(to)
                        .name(username)
                        .build()
        );

        Map<String, Object> templateParams = Map.of(
                "USER_NAME", username,
                "VERIFICATION_LINK", verificationLink
        );

        SendSmtpEmail sendSmtpEmail = SendSmtpEmail.builder()
                .sender(sender)
                .to(recipients)
                .templateId(brevo.getTemplates().getAuthVerification())
                .params(templateParams)
                .build();

        return brevoService.sendTransacEmail(sendSmtpEmail);
    }

    /**
     * Builds the verification URL from the configured application issuer and
     * verification path.
     *
     * @param token the opaque verification token to embed in the query string
     * @return the fully qualified verification URL
     */
    private String buildVerificationLink(String token) {
        return app.getJwt().getIssuer()
                + app.getMail().getVerificationPath()
                + "?token=" + token;
    }
}