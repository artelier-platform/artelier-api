package com.artelier.api.auth.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.user.enums.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("UserJwtService")
class UserJwtServiceTest {

    private static final String SECRET = "test-secret-key-please-change-me-0123456789abcdef";
    private static final String KEY_ID = "test-key-id-987654321";
    private static final String ISSUER = "https://auth.miempresa-test.local";

    private UserJwtService userJwtService;
    private SecretKey signingKey;
    private UUID userId;
    private UUID sessionId;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        appProperties.getJwt().setIssuer(ISSUER);

        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret(SECRET);
        jwtProperties.setKeyId(KEY_ID);
        jwtProperties.setAccessExpirationMinutes(15);
        jwtProperties.setRefreshExpirationDays(7);
        jwtProperties.setVerificationExpirationHours(24);

        userJwtService = new UserJwtService(jwtProperties, appProperties);

        signingKey = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        userId = UUID.randomUUID();
        sessionId = UUID.randomUUID();
    }

    // =========================================================
    // generateAccessToken
    // =========================================================

    @Nested
    @DisplayName("generateAccessToken")
    class GenerateAccessToken {

        @Test
        @DisplayName("emits a token signed with the configured secret and carrying sub, jti, role, reason and issuer")
        void emitsSignedTokenWithExpectedClaims() {
            String token = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(ISSUER)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            assertThat(claims.getSubject()).isEqualTo(userId.toString());
            assertThat(claims.getId()).isEqualTo(sessionId.toString());
            assertThat(claims.get("role", String.class)).isEqualTo(Role.BUYER.name());
            assertThat(claims.get("reason", String.class)).isEqualTo(TokenReason.ACCESS.name());
            assertThat(claims.getIssuer()).isEqualTo(ISSUER);
        }

        @Test
        @DisplayName("rejects null userId / sessionId / role")
        void rejectsNullArguments() {
            assertThatThrownBy(() -> userJwtService.generateAccessToken(null, sessionId, Role.BUYER))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("userId");

            assertThatThrownBy(() -> userJwtService.generateAccessToken(userId, null, Role.BUYER))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("sessionId");

            assertThatThrownBy(() -> userJwtService.generateAccessToken(userId, sessionId, null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("role");
        }

        @Test
        @DisplayName("honours every Role value (BUYER / ADMIN)")
        void honoursEveryRole() {
            for (Role role : Role.values()) {
                String token = userJwtService.generateAccessToken(userId, sessionId, role);
                assertThat(userJwtService.extractRole(token)).isEqualTo(role);
            }
        }
    }

    // =========================================================
    // generateRefreshToken
    // =========================================================

    @Nested
    @DisplayName("generateRefreshToken")
    class GenerateRefreshToken {

        @Test
        @DisplayName("emits a refresh token whose reason is REFRESH and with no role claim")
        void emitsRefreshTokenWithoutRole() {
            String token = userJwtService.generateRefreshToken(userId, sessionId);

            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(ISSUER)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            assertThat(claims.getSubject()).isEqualTo(userId.toString());
            assertThat(claims.getId()).isEqualTo(sessionId.toString());
            assertThat(claims.get("reason", String.class)).isEqualTo(TokenReason.REFRESH.name());
            assertThat(claims.get("role")).isNull();
        }

        @Test
        @DisplayName("rejects null userId / sessionId")
        void rejectsNullArguments() {
            assertThatThrownBy(() -> userJwtService.generateRefreshToken(null, sessionId))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> userJwtService.generateRefreshToken(userId, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    // =========================================================
    // generateEmailVerificationToken
    // =========================================================

    @Nested
    @DisplayName("generateEmailVerificationToken")
    class GenerateEmailVerificationToken {

        @Test
        @DisplayName("emits a verification token carrying the email claim and reason EMAIL_VERIFICATION")
        void emitsVerificationToken() {
            String email = "alice@artelier.com";
            String token = userJwtService.generateEmailVerificationToken(userId, email);

            assertThat(userJwtService.extractEmail(token)).isEqualTo(email);
            assertThat(userJwtService.extractReason(token)).isEqualTo(TokenReason.EMAIL_VERIFICATION);
            assertThat(userJwtService.extractUserId(token)).isEqualTo(userId);
        }

        @Test
        @DisplayName("rejects null userId / email, and blank email")
        void rejectsInvalidArguments() {
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(null, "a@b.com"))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(userId, null))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(userId, "   "))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("blank");
        }
    }

    // =========================================================
    // extractores
    // =========================================================

    @Nested
    @DisplayName("extractors")
    class Extractors {

        @Test
        @DisplayName("extractUserId and extractSessionId round-trip the UUIDs")
        void roundTripsUuids() {
            String token = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            assertThat(userJwtService.extractUserId(token)).isEqualTo(userId);
            assertThat(userJwtService.extractSessionId(token)).isEqualTo(sessionId);
        }

        @Test
        @DisplayName("extractUserId throws JwtException when sub is not a UUID")
        void extractUserIdRejectsBadSubject() {
            String token = Jwts.builder()
                    .id(sessionId.toString())
                    .subject("not-a-uuid")
                    .issuer(ISSUER)
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractUserId(token))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("extractRole throws JwtException when role claim is missing")
        void extractRoleRejectsMissingClaim() {
            String token = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractRole(token))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("Role claim");
        }

        @Test
        @DisplayName("extractRole throws JwtException when role is not a valid enum value")
        void extractRoleRejectsUnknownValue() {
            String token = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .claim("role", "SUPERADMIN")
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractRole(token))
                    .isInstanceOf(JwtException.class);
        }
    }

    // =========================================================
    // validateReason / validateToken
    // =========================================================

    @Nested
    @DisplayName("validateReason / validateToken")
    class Validation {

        @Test
        @DisplayName("validateReason accepts a matching reason and rejects a different one")
        void validateReasonChecksReason() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            userJwtService.validateReason(access, TokenReason.ACCESS);

            assertThatThrownBy(() -> userJwtService.validateReason(access, TokenReason.REFRESH))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("validateToken returns true only for a matching reason and a valid signature")
        void validateTokenReturnsBoolean() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            assertThat(userJwtService.validateToken(access, TokenReason.ACCESS)).isTrue();
            assertThat(userJwtService.validateToken(access, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken("garbage", TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("validateReason rejects null expected reason")
        void validateReasonRejectsNull() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            assertThatThrownBy(() -> userJwtService.validateReason(access, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}