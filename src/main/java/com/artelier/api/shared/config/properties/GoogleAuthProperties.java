package com.artelier.api.shared.config.properties;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for Google OAuth / Sign-In properties under the
 * {@code google.auth} namespace.
 *
 * <p>Holds the OAuth 2.0 client identifier used to validate the {@code aud}
 * claim of ID tokens received from the frontend, plus issuer and JWK metadata
 * for decoding tokens.</p>
 *
 * <p>Example properties:</p>
 * <pre>
 * google.auth.client-id=616424511168-qn4ssoj8mhqq6f0mh5479slhmud7phr.apps.googleusercontent.com
 * google.auth.issuer-uri=https://accounts.google.com
 * google.auth.jwk-set-uri=https://www.googleapis.com/oauth2/v3/certs
 * </pre>
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "google.auth")
public class GoogleAuthProperties {

    /**
     * OAuth 2.0 Web Client ID created in Google Cloud Console. Must match the
     * {@code aud} claim of ID tokens verified by the backend.
     */
    @NotBlank
    private String clientId;

    /**
     * Expected OpenID Connect issuer for Google ID tokens.
     */
    @NotBlank
    private String issuerUri = "https://accounts.google.com";

    /**
     * JSON Web Key Set URI used to verify Google ID token signatures.
     */
    @NotBlank
    private String jwkSetUri = "https://www.googleapis.com/oauth2/v3/certs";
}