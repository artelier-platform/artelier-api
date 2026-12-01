package com.artelier.api.integration.wompi.config;

import com.artelier.api.shared.config.properties.WompiProperties;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Feign request interceptor that injects the Wompi private key as a Bearer
 * token into every outgoing request to the Wompi API.
 *
 * <p>The private key is sourced from {@link WompiProperties}.</p>
 */
@Component
@RequiredArgsConstructor
public class WompiAuthRequestInterceptor implements RequestInterceptor {

    private final WompiProperties wompi;

    /**
     * {@inheritDoc}
     */
    @Override
    public void apply(RequestTemplate template) {
        template.header("Authorization", "Bearer " + wompi.getPrivateKey());
    }
}