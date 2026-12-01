package com.artelier.api.integration.wompi.config;

import com.artelier.api.shared.config.properties.WompiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;

/**
 * Feign configuration for the Wompi client. Provides the authentication
 * interceptor and the custom error decoder.
 *
 * <p>Note: unlike {@link WompiAuthRequestInterceptor}, this configuration class
 * is <b>not</b> annotated with {@link org.springframework.context.annotation.Configuration}.
 * Feign instantiates it per client and wires the beans into the client's
 * dedicated child context, so it must stay in this shape to avoid leaking
 * into the global application context.</p>
 *
 * <p>The private key is sourced from {@link WompiProperties}.</p>
 */
@RequiredArgsConstructor
public class WompiFeignConfig {

    private final WompiProperties wompi;

    /**
     * Returns a request interceptor that adds the {@code Authorization} header
     * with the Wompi private key on every outgoing request.
     *
     * @return the auth request interceptor
     */
    @Bean
    public RequestInterceptor wompiAuthRequestInterceptor() {
        return template ->
                template.header(
                        "Authorization",
                        "Bearer " + wompi.getPrivateKey()
                );
    }

    /**
     * Returns the error decoder that translates Wompi error responses into
     * {@link com.artelier.api.integration.wompi.exception.WompiException}.
     *
     * @param objectMapper the Jackson mapper used to parse the error body
     * @return the Wompi error decoder
     */
    @Bean
    public ErrorDecoder wompiErrorDecoder(ObjectMapper objectMapper) {
        return new WompiErrorDecoder(objectMapper);
    }
}