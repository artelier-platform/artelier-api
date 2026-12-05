package com.artelier.api.integration.mail.service.impl;

import com.artelier.api.integration.mail.dto.request.SendSmtpEmail;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailSender;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailTo;
import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;
import com.artelier.api.integration.mail.exception.EmailDeliveryException;
import com.artelier.api.integration.mail.service.BrevoService;
import com.artelier.api.integration.mail.service.VerificationMailSender;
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
 *
 * <h2>Position in the flow</h2>
 * <p>This class is the terminal step of the asynchronous email verification
 * pipeline: it is invoked by {@code EmailVerificationConsumer} for each
 * {@code EmailVerificationRequested} event consumed from Kafka. It therefore
 * runs outside any request scope, which is why it does not rely on
 * {@code SecurityContextHolder} or {@code RequestContextHolder} and instead
 * resolves everything it needs from its constructor-injected collaborators.</p>
 *
 * <h2>Failure semantics</h2>
 * <ul>
 *   <li>A missing user record raises {@link UserEmailNotFoundException}, which
 *       the Kafka error handler treats as <b>non-retryable</b>: the event is
 *       routed straight to the DLT without consuming the retry budget.</li>
 *   <li>A transport-level failure from Brevo is wrapped in
 *       {@link EmailDeliveryException}, which is <b>retryable</b>: the Kafka
 *       error handler retries with exponential backoff and, if the failure
 *       persists, forwards the event to the DLT.</li>
 * </ul>
 *
 * <p>Only {@link FeignException} is translated; any other {@link RuntimeException}
 * propagates unchanged and is handled by the default Kafka error handling
 * policy. This is intentional: only failures known to originate from the
 * Brevo client are classified as delivery failures.</p>
 */
@Service
@RequiredArgsConstructor
public class VerificationMailSenderImpl implements VerificationMailSender {

    /**
     * Detail message used when wrapping a {@link FeignException} into an
     * {@link EmailDeliveryException}.
     */
    private static final String DELIVERY_ERROR_MESSAGE =
            "The verification email could not be sent.";

    private final BrevoService brevoService;
    private final UserEmailRepository userEmailRepository;
    private final AppProperties app;
    private final BrevoProperties brevo;

    /**
     * {@inheritDoc}
     *
     * <p>Resolves the recipient's username from {@code userEmailRepository},
     * builds the verification link, and submits the message to Brevo's
     * transactional email API.</p>
     *
     * <p>The recipient's display name in the email is the user's username,
     * not the email address, so that the message is personalized consistently
     * with the rest of the application.</p>
     *
     * <p>If Brevo responds with an error, the original {@link FeignException}
     * is preserved as the cause of the thrown {@link EmailDeliveryException}
     * so that the Kafka error handler's logs include the upstream status and
     * body for diagnosis.</p>
     *
     * @throws UserEmailNotFoundException if no user email record is found for
     *                                    the specified recipient address; this
     *                                    is treated as a permanent,
     *                                    non-retryable error by the Kafka
     *                                    error handler
     * @throws EmailDeliveryException     if the Brevo API call fails; this is
     *                                    treated as a transient, retryable
     *                                    error by the Kafka error handler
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
                .orElseThrow(() -> UserEmailNotFoundException.byAddress(to));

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

        try {
            return brevoService.sendTransacEmail(sendSmtpEmail);

        } catch (FeignException e) {
            throw EmailDeliveryException.of(DELIVERY_ERROR_MESSAGE, e);
        }
    }

    /**
     * Builds the verification URL from the configured application issuer and
     * verification path.
     *
     * <p>The resulting URL has the form
     * {@code <issuer><verificationPath>?token=<token>}. The issuer is expected
     * to be an absolute base URL (e.g. {@code https://app.artelier.com}) and
     * the verification path to start with a slash (e.g.
     * {@code /auth/verify}); no separator is inserted between them, so the
     * concatenation is only correct if both properties respect that
     * convention.</p>
     *
     * @param token the opaque verification token to embed in the query string;
     *              must not be {@code null} and is expected to be URL-safe
     *              (base64url or hex), since it is concatenated without
     *              encoding
     * @return the fully qualified verification URL
     */
    private String buildVerificationLink(String token) {
        return app.getMail().getFrontendUrl()
                + app.getMail().getVerificationPath()
                + "?token=" + token;
    }
}