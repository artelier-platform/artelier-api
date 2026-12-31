package com.artelier.api.shared.config;

import com.artelier.api.shared.config.properties.GoogleAuthProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.util.Set;

/**
 * Configuration for Google Sign-In JWT decoding and validation.
 */
@Configuration
public class GoogleAuthConfig {

    // ─── Beans ────────────────────────────────────────────────────────────────

    /**
     * Creates a {@link JwtDecoder} that verifies Google ID tokens against the
     * configured JWKS URI and accepts issuers with or without the {@code https://} scheme.
     *
     * @param properties Google OAuth/OIDC configuration properties
     * @return configured {@link JwtDecoder} instance
     */
    @Bean
    public JwtDecoder googleJwtDecoder(GoogleAuthProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(properties.getJwkSetUri()).build();

        // Google emits the issuer both with and without the scheme
        String issuer = properties.getIssuerUri();
        Set<String> issuers = Set.of(issuer, issuer.replaceFirst("^https://", ""));

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                new JwtClaimValidator<>("iss",
                        iss -> issuers.contains(iss.toString()))));
        return decoder;
    }
}