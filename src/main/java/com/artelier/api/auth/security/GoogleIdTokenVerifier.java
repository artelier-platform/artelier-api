package com.artelier.api.auth.security;

import com.artelier.api.auth.model.GoogleTokenClaims;
import com.artelier.api.shared.config.properties.GoogleAuthProperties;
import com.artelier.api.shared.exception.ArtelierException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class GoogleIdTokenVerifier {

    private final JwtDecoder googleJwtDecoder;
    private final GoogleAuthProperties properties;

    public GoogleIdTokenVerifier(
            @Qualifier("googleJwtDecoder") JwtDecoder googleJwtDecoder,
            GoogleAuthProperties properties) {
        this.googleJwtDecoder = googleJwtDecoder;
        this.properties = properties;
    }

    public GoogleTokenClaims verify(String idToken) {
        Jwt jwt;
        try {
            jwt = googleJwtDecoder.decode(idToken);
        } catch (JwtException ex) {
            throw ArtelierException.unauthorized("Invalid or expired Google ID token");
        }

        List<String> audience = jwt.getAudience();
        if (audience == null || !audience.contains(properties.getClientId())) {
            throw ArtelierException.unauthorized("Invalid Google token audience");
        }

        Boolean emailVerified = jwt.getClaimAsBoolean("email_verified");
        if (!Boolean.TRUE.equals(emailVerified)) {
            throw ArtelierException.unauthorized("Google email is not verified");
        }

        String subject = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        if (subject == null || subject.isBlank() || email == null || email.isBlank()) {
            throw ArtelierException.unauthorized("Google ID token missing required claims");
        }

        return new GoogleTokenClaims(
                subject,
                email,
                true,
                jwt.getClaimAsString("name"),
                jwt.getClaimAsString("given_name"),
                jwt.getClaimAsString("family_name")
        );
    }
}