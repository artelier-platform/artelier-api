package com.artelier.api.integration.mail.service;

import com.artelier.api.integration.mail.config.BrevoAuthInterceptor;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmail;
import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Spring Cloud OpenFeign client for the Brevo transactional email API.
 *
 * <p>Authentication is injected through {@link BrevoAuthInterceptor}, which
 * adds the {@code api-key} header to every request.</p>
 *
 * <p>The base URL is resolved from the {@code brevo.base-url} property.</p>
 */
@SuppressWarnings("unused")
@FeignClient(
        name = "brevo-client",
        url = "${brevo.base-url}",
        configuration = BrevoAuthInterceptor.class
)
public interface BrevoService {

    /**
     * Sends a transactional email through the Brevo API endpoint.
     *
     * @param sendSmtpEmail the payload containing email details
     * @return a {@link CreateSmtpEmail} response object containing transaction details
     */
    @PostMapping("/smtp/email")
    CreateSmtpEmail sendTransacEmail(@RequestBody SendSmtpEmail sendSmtpEmail);
}