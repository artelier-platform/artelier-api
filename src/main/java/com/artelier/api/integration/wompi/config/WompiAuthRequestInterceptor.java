package com.artelier.api.integration.wompi.config;
import com.artelier.api.shared.config.properties.WompiProperties;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.RequiredArgsConstructor;
@RequiredArgsConstructor
public class WompiAuthRequestInterceptor implements RequestInterceptor {
    private final WompiProperties wompi;
    @Override
    public void apply(RequestTemplate template) {
        template.header("Authorization", "Bearer " + wompi.getPrivateKey());
    }
}
