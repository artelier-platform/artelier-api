package com.artelier.api.integration.wompi.config;
import com.artelier.api.shared.config.properties.WompiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
@RequiredArgsConstructor
public class WompiFeignConfig {
    private final WompiProperties wompi;
    @Bean
    public RequestInterceptor wompiAuthRequestInterceptor() {
        return new WompiAuthRequestInterceptor(wompi);
    }
    @Bean
    public ErrorDecoder wompiErrorDecoder(ObjectMapper objectMapper) {
        return new WompiErrorDecoder(objectMapper);
    }
}
