package com.artelier.api.auth.security;

import com.artelier.api.auth.model.GoogleTokenClaims;
import com.artelier.api.shared.config.properties.GoogleAuthProperties;
import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleIdTokenVerifierTest {

    private static final String CLIENT_ID = "google-client-id.apps.googleusercontent.com";
    private static final String TOKEN = "raw-google-jwt";

    @Mock private JwtDecoder googleJwtDecoder;

    private GoogleIdTokenVerifier verifier;

    @BeforeEach
    void setUp() {
        GoogleAuthProperties properties = new GoogleAuthProperties();
        properties.setClientId(CLIENT_ID);
        verifier = new GoogleIdTokenVerifier(googleJwtDecoder, properties);
    }

    private Jwt jwtWith(List<String> aud, Boolean emailVerified, String sub) {
        Jwt.Builder builder = Jwt.withTokenValue(TOKEN)
                .header("alg", "RS256")
                .issuedAt(Instant.now().minusSeconds(10))
                .expiresAt(Instant.now().plusSeconds(300));
        if (aud != null) {
            builder.audience(aud);
        }
        if (sub != null) {
            builder.subject(sub);
        }
        builder.claim("email", "gero@example.com");
        if (emailVerified != null) {
            builder.claim("email_verified", emailVerified);
        }
        builder.claim("name", "Geronimo Rodriguez")
                .claim("given_name", "Geronimo")
                .claim("family_name", "Rodriguez");
        return builder.build();
    }

    @Test
    void verify_validToken_returnsClaims() {
        when(googleJwtDecoder.decode(TOKEN))
                .thenReturn(jwtWith(List.of(CLIENT_ID), true, "sub-1"));

        GoogleTokenClaims claims = verifier.verify(TOKEN);

        assertThat(claims.subject()).isEqualTo("sub-1");
        assertThat(claims.email()).isEqualTo("gero@example.com");
        assertThat(claims.emailVerified()).isTrue();
        assertThat(claims.givenName()).isEqualTo("Geronimo");
    }

    @Test
    void verify_decoderThrows_returns401() {
        when(googleJwtDecoder.decode(TOKEN)).thenThrow(new JwtException("expired"));

        assertThatThrownBy(() -> verifier.verify(TOKEN))
                .isInstanceOf(ArtelierException.class)
                .extracting(ex -> ((ArtelierException) ex).getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void verify_wrongAudience_returns401() {
        when(googleJwtDecoder.decode(TOKEN))
                .thenReturn(jwtWith(List.of("other-client"), true, "sub-1"));

        assertThatThrownBy(() -> verifier.verify(TOKEN))
                .isInstanceOf(ArtelierException.class)
                .extracting(ex -> ((ArtelierException) ex).getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void verify_emailNotVerified_returns401() {
        when(googleJwtDecoder.decode(TOKEN))
                .thenReturn(jwtWith(List.of(CLIENT_ID), false, "sub-1"));

        assertThatThrownBy(() -> verifier.verify(TOKEN))
                .isInstanceOf(ArtelierException.class)
                .extracting(ex -> ((ArtelierException) ex).getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void verify_missingSubjectOrEmail_returns401() {
        when(googleJwtDecoder.decode(TOKEN))
                .thenReturn(jwtWith(List.of(CLIENT_ID), true, " "));

        assertThatThrownBy(() -> verifier.verify(TOKEN))
                .isInstanceOf(ArtelierException.class)
                .extracting(ex -> ((ArtelierException) ex).getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}