package com.artelier.api.integration.mail.config;

import com.artelier.api.shared.config.properties.BrevoProperties;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feign configuration that injects the Brevo API key and default content
 * headers into every outgoing request to the Brevo REST API.
 *
 * <p>The API key is sourced from {@link BrevoProperties}.</p>
 */
@Configuration
@RequiredArgsConstructor
public class BrevoAuthInterceptor {

    private final BrevoProperties brevo;

    /**
     * Builds the request interceptor that adds the Brevo API key and standard
     * content headers.
     *
     * @return the Brevo request interceptor
     */
    @Bean
    public RequestInterceptor brevoRequestInterceptor() {
        return (RequestTemplate template) -> {
            template.header("api-key", brevo.getApiKey());
            template.header("accept", "application/json");
            template.header("content-type", "application/json");
        };
    }
}