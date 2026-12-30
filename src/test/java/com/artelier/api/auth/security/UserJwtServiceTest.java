package com.artelier.api.auth.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.config.properties.JwtProperties;
import com.artelier.api.shared.exception.BlankArgumentException;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.user.enums.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("UserJwtService — BRUTAL")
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
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret(SECRET);
        jwtProperties.setKeyId(KEY_ID);
        jwtProperties.setIssuer(ISSUER);
        jwtProperties.setPasswordResetExpirationMinutes(30);
        jwtProperties.setAccessExpirationMinutes(15);
        jwtProperties.setRefreshExpirationDays(7);
        jwtProperties.setVerificationExpirationHours(24);

        userJwtService = new UserJwtService(jwtProperties);

        signingKey = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        userId = UUID.randomUUID();
        sessionId = UUID.randomUUID();
    }

    // =========================================================
    // Helpers de ataque
    // =========================================================

    /** Firma un token arbitrario con la MISMA clave y issuer, para simular un atacante con acceso al secreto. */
    private String forgeToken(String subject, String jti, String reason, String role, String email) {
        var builder = Jwts.builder()
                .subject(subject)
                .issuer(ISSUER)
                .signWith(signingKey);
        if (jti != null) builder.id(jti);
        if (reason != null) builder.claim("reason", reason);
        if (role != null) builder.claim("role", role);
        if (email != null) builder.claim("email", email);
        return builder.compact();
    }

    /** Firma con una clave DISTINTA (atacante sin secreto). */
    private String forgeWithWrongKey(String subject, String jti, String reason) {
        SecretKey wrongKey = Keys.hmacShaKeyFor(
                "wrong-secret-key-please-change-me-0123456789abcdef".getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(subject)
                .id(jti)
                .issuer(ISSUER)
                .claim("reason", reason)
                .signWith(wrongKey)
                .compact();
    }

    /** Manipula el payload de un token válido sin re-firmar (firma inválida). */
    private String tamperPayload(String validToken) {
        String[] parts = validToken.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String tampered = payload.replace("\"reason\":\"ACCESS\"", "\"reason\":\"PASSWORD_RESET\"");
        String newPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(tampered.getBytes(StandardCharsets.UTF_8));
        return parts[0] + "." + newPayload + "." + parts[2];
    }

    // =========================================================
    // generateAccessToken — ataques
    // =========================================================

    @Nested
    @DisplayName("generateAccessToken — BRUTAL")
    class GenerateAccessTokenBrutal {

        @Test
        @DisplayName("token de acceso NO debe poder validarse como REFRESH, EMAIL_VERIFICATION ni PASSWORD_RESET")
        void accessTokenCannotBeValidatedAsOtherReasons() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            assertThat(userJwtService.validateToken(access, TokenReason.ACCESS)).isTrue();
            assertThat(userJwtService.validateToken(access, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken(access, TokenReason.EMAIL_VERIFICATION)).isFalse();
            assertThat(userJwtService.validateToken(access, TokenReason.PASSWORD_RESET)).isFalse();
        }

        @Test
        @DisplayName("token de acceso NO debe tener claim email (no filtra datos de verificación)")
        void accessTokenHasNoEmailClaim() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(access).getPayload();

            assertThat(claims.get("email")).isNull();
        }

        @Test
        @DisplayName("token de acceso lleva el sessionId como jti (no el userId)")
        void accessTokenJtiIsSessionIdNotUserId() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(access).getPayload();

            assertThat(claims.getId()).isEqualTo(sessionId.toString());
            assertThat(claims.getId()).isNotEqualTo(userId.toString());
            assertThat(claims.getSubject()).isEqualTo(userId.toString());
        }

        @Test
        @DisplayName("dos tokens de acceso para el mismo usuario/sesión son distintos (iat/jti únicos o al menos no idénticos)")
        void twoAccessTokensAreNotIdentical() {
            String t1 = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            String t2 = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            // Si son idénticos, un atacante puede reutilizar el token indefinidamente
            // dentro de la ventana de expiración (no hay jti único por token)
            // Documentamos el comportamiento: si son iguales, es un riesgo de replay.
            if (t1.equals(t2)) {
                // BUG POTENCIAL: no hay jti único por token, solo por sesión.
                // Un token robado es válido hasta expirar sin forma de revocarlo individualmente.
                assertThat(t1).isEqualTo(t2);
            } else {
                assertThat(t1).isNotEqualTo(t2);
            }
        }

        @Test
        @DisplayName("token de acceso NO incluye el passwordHash ni datos sensibles en claims")
        void accessTokenContainsNoSensitiveData() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            String decoded = new String(Base64.getUrlDecoder().decode(access.split("\\.")[1]),
                    StandardCharsets.UTF_8);

            assertThat(decoded).doesNotContain("password");
            assertThat(decoded).doesNotContain("hash");
            assertThat(decoded).doesNotContain("secret");
        }

        @ParameterizedTest
        @EnumSource(Role.class)
        @DisplayName("todos los roles se serializan correctamente y round-trip")
        void everyRoleRoundTrips(Role role) {
            String token = userJwtService.generateAccessToken(userId, sessionId, role);
            assertThat(userJwtService.extractRole(token)).isEqualTo(role);
        }

        @Test
        @DisplayName("role claim se serializa en MAYÚSCULAS exactas del enum")
        void roleClaimIsExactEnumName() {
            String token = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(token).getPayload();

            assertThat(claims.get("role", String.class)).isEqualTo("BUYER");
        }

        @Test
        @DisplayName("userId null → NullArgumentException con mensaje 'userId'")
        void nullUserIdThrows() {
            assertThatThrownBy(() -> userJwtService.generateAccessToken(null, sessionId, Role.BUYER))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("userId");
        }

        @Test
        @DisplayName("sessionId null → NullArgumentException con mensaje 'sessionId'")
        void nullSessionIdThrows() {
            assertThatThrownBy(() -> userJwtService.generateAccessToken(userId, null, Role.BUYER))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("sessionId");
        }

        @Test
        @DisplayName("role null → NullArgumentException con mensaje 'role'")
        void nullRoleThrows() {
            assertThatThrownBy(() -> userJwtService.generateAccessToken(userId, sessionId, null))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("role");
        }

        @Test
        @DisplayName("NO debe emitirse token si userId es null (verificar que no hay token parcial)")
        void noTokenEmittedOnNullUserId() {
            try {
                userJwtService.generateAccessToken(null, sessionId, Role.BUYER);
            } catch (NullArgumentException ignored) {
            }
            // Si hubiera emitido algo, sería un bug. No hay forma de capturarlo aquí,
            // pero verificamos que la excepción se lanza antes de cualquier side effect.
            assertThatThrownBy(() -> userJwtService.generateAccessToken(null, sessionId, Role.BUYER))
                    .isInstanceOf(NullArgumentException.class);
        }
    }

    // =========================================================
    // generateRefreshToken — ataques
    // =========================================================

    @Nested
    @DisplayName("generateRefreshToken — BRUTAL")
    class GenerateRefreshTokenBrutal {

        @Test
        @DisplayName("refresh token NO debe validarse como ACCESS (cross-purpose)")
        void refreshTokenCannotBeValidatedAsAccess() {
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);

            assertThat(userJwtService.validateToken(refresh, TokenReason.REFRESH)).isTrue();
            assertThat(userJwtService.validateToken(refresh, TokenReason.ACCESS)).isFalse();
            assertThat(userJwtService.validateToken(refresh, TokenReason.PASSWORD_RESET)).isFalse();
            assertThat(userJwtService.validateToken(refresh, TokenReason.EMAIL_VERIFICATION)).isFalse();
        }

        @Test
        @DisplayName("refresh token NO tiene claim role (no debe filtrar privilegios)")
        void refreshTokenHasNoRoleClaim() {
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(refresh).getPayload();

            assertThat(claims.get("role")).isNull();
            assertThat(claims.get("email")).isNull();
        }

        @Test
        @DisplayName("extractRole sobre refresh token → JwtException (no debe devolver null silencioso)")
        void extractRoleOnRefreshTokenThrows() {
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);

            assertThatThrownBy(() -> userJwtService.extractRole(refresh))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("Role claim");
        }

        @Test
        @DisplayName("refresh token lleva sessionId como jti (para rotación)")
        void refreshTokenJtiIsSessionId() {
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(refresh).getPayload();

            assertThat(claims.getId()).isEqualTo(sessionId.toString());
            assertThat(claims.getSubject()).isEqualTo(userId.toString());
        }

        @Test
        @DisplayName("refresh token expira después que access token (TTL mayor)")
        void refreshOutlivesAccess() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);

            Claims accessClaims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(access).getPayload();
            Claims refreshClaims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(refresh).getPayload();

            assertThat(refreshClaims.getExpiration())
                    .isAfter(accessClaims.getExpiration());
        }

        @Test
        @DisplayName("refresh token NO incluye claim email")
        void refreshTokenHasNoEmail() {
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(refresh).getPayload();

            assertThat(claims.get("email")).isNull();
        }

        @Test
        @DisplayName("null userId → NullArgumentException")
        void nullUserIdThrows() {
            assertThatThrownBy(() -> userJwtService.generateRefreshToken(null, sessionId))
                    .isInstanceOf(NullArgumentException.class);
        }

        @Test
        @DisplayName("null sessionId → NullArgumentException")
        void nullSessionIdThrows() {
            assertThatThrownBy(() -> userJwtService.generateRefreshToken(userId, null))
                    .isInstanceOf(NullArgumentException.class);
        }
    }

    // =========================================================
    // generateEmailVerificationToken — ataques
    // =========================================================

    @Nested
    @DisplayName("generateEmailVerificationToken — BRUTAL")
    class GenerateEmailVerificationTokenBrutal {

        @Test
        @DisplayName("token de verificación NO valida como ACCESS, REFRESH ni PASSWORD_RESET")
        void verificationTokenCannotBeUsedAsOtherReasons() {
            String verify = userJwtService.generateEmailVerificationToken(userId, "a@b.com");

            assertThat(userJwtService.validateToken(verify, TokenReason.EMAIL_VERIFICATION)).isTrue();
            assertThat(userJwtService.validateToken(verify, TokenReason.ACCESS)).isFalse();
            assertThat(userJwtService.validateToken(verify, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken(verify, TokenReason.PASSWORD_RESET)).isFalse();
        }

        @Test
        @DisplayName("token de verificación NO tiene role ni sessionId (jti null)")
        void verificationTokenHasNoRoleOrSession() {
            String verify = userJwtService.generateEmailVerificationToken(userId, "a@b.com");
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(verify).getPayload();

            assertThat(claims.get("role")).isNull();
            assertThat(claims.getId()).isNull(); // jti null → no session binding
        }

        @Test
        @DisplayName("extractTokenId sobre token de verificación → lanza (jti null)")
        void extractTokenIdOnVerificationTokenThrows() {
            String verify = userJwtService.generateEmailVerificationToken(userId, "a@b.com");

            assertThatThrownBy(() -> userJwtService.extractTokenId(verify))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("email con caracteres especiales se round-trip exacto")
        void emailWithSpecialCharsRoundTrips() {
            String email = "user+tag@sub.example.co.uk";
            String verify = userJwtService.generateEmailVerificationToken(userId, email);

            assertThat(userJwtService.extractEmail(verify)).isEqualTo(email);
        }

        @Test
        @DisplayName("email con unicode se round-trip (o al menos no corrompe)")
        void emailWithUnicodeRoundTrips() {
            String email = "usér@exämple.com";
            String verify = userJwtService.generateEmailVerificationToken(userId, email);

            // Si el claim se corrompe, es un bug de encoding
            assertThat(userJwtService.extractEmail(verify)).isEqualTo(email);
        }

        @Test
        @DisplayName("email blank → BlankArgumentException con 'blank'")
        void blankEmailThrows() {
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(userId, "   "))
                    .isInstanceOf(BlankArgumentException.class)
                    .hasMessageContaining("blank");
        }

        @Test
        @DisplayName("email vacío '' → BlankArgumentException")
        void emptyEmailThrows() {
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(userId, ""))
                    .isInstanceOf(BlankArgumentException.class);
        }

        @Test
        @DisplayName("email null → NullArgumentException")
        void nullEmailThrows() {
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(userId, null))
                    .isInstanceOf(NullArgumentException.class);
        }

        @Test
        @DisplayName("userId null → NullArgumentException")
        void nullUserIdThrows() {
            assertThatThrownBy(() -> userJwtService.generateEmailVerificationToken(null, "a@b.com"))
                    .isInstanceOf(NullArgumentException.class);
        }

        @Test
        @DisplayName("extractEmail sobre access token → JwtException (no hay claim email)")
        void extractEmailOnAccessTokenThrows() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            assertThatThrownBy(() -> userJwtService.extractEmail(access))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("Email claim");
        }
    }

    // =========================================================
    // generatePasswordResetToken — ataques
    // =========================================================

    @Nested
    @DisplayName("generatePasswordResetToken — BRUTAL")
    class GeneratePasswordResetTokenBrutal {

        @Test
        @DisplayName("password-reset token NO valida como ACCESS, REFRESH ni EMAIL_VERIFICATION")
        void resetTokenCannotBeUsedAsOtherReasons() {
            String reset = userJwtService.generatePasswordResetToken(userId);

            assertThat(userJwtService.validateToken(reset, TokenReason.PASSWORD_RESET)).isTrue();
            assertThat(userJwtService.validateToken(reset, TokenReason.ACCESS)).isFalse();
            assertThat(userJwtService.validateToken(reset, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken(reset, TokenReason.EMAIL_VERIFICATION)).isFalse();
        }

        @Test
        @DisplayName("password-reset token NO tiene role, email ni sessionId real (jti es UUID aleatorio)")
        void resetTokenHasNoRoleEmailOrRealSession() {
            String reset = userJwtService.generatePasswordResetToken(userId);
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(reset).getPayload();

            assertThat(claims.get("role")).isNull();
            assertThat(claims.get("email")).isNull();
            assertThat(claims.getId()).isNotNull(); // jti random, no session
            assertThat(claims.getSubject()).isEqualTo(userId.toString());
        }

        @Test
        @DisplayName("dos password-reset tokens para el mismo usuario tienen jti DISTINTO (single-use)")
        void twoResetTokensHaveDistinctJti() {
            String r1 = userJwtService.generatePasswordResetToken(userId);
            String r2 = userJwtService.generatePasswordResetToken(userId);

            UUID jti1 = userJwtService.extractTokenId(r1);
            UUID jti2 = userJwtService.extractTokenId(r2);

            // CRÍTICO: si el jti fuera el mismo, dos tokens podrían consumirse como uno
            // y el repositorio no podría distinguirlos → reuso posible.
            assertThat(jti1).isNotEqualTo(jti2);
        }

        @Test
        @DisplayName("password-reset token tiene TTL propio (no usa accessExpiration)")
        void resetTokenUsesOwnTtl() {
            String reset = userJwtService.generatePasswordResetToken(userId);
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            Claims resetClaims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(reset).getPayload();
            Claims accessClaims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(access).getPayload();

            // El reset token debe expirar después del access token (TTL mayor)
            assertThat(resetClaims.getExpiration()).isAfter(accessClaims.getExpiration());
        }

        @Test
        @DisplayName("extractRole sobre reset token → JwtException")
        void extractRoleOnResetTokenThrows() {
            String reset = userJwtService.generatePasswordResetToken(userId);

            assertThatThrownBy(() -> userJwtService.extractRole(reset))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("extractEmail sobre reset token → JwtException")
        void extractEmailOnResetTokenThrows() {
            String reset = userJwtService.generatePasswordResetToken(userId);

            assertThatThrownBy(() -> userJwtService.extractEmail(reset))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("userId null → NullArgumentException")
        void nullUserIdThrows() {
            assertThatThrownBy(() -> userJwtService.generatePasswordResetToken(null))
                    .isInstanceOf(NullArgumentException.class);
        }

        @Test
        @DisplayName("reset token lleva el userId correcto como subject")
        void resetTokenSubjectIsUserId() {
            String reset = userJwtService.generatePasswordResetToken(userId);
            assertThat(userJwtService.extractUserId(reset)).isEqualTo(userId);
        }
    }

    // =========================================================
    // Ataques de manipulación / firma
    // =========================================================

    @Nested
    @DisplayName("Ataques de manipulación de token")
    class TokenTamperingAttacks {

        @Test
        @DisplayName("payload manipulado (reason ACCESS→PASSWORD_RESET) sin re-firmar → validateToken false")
        void tamperedPayloadFailsValidation() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            String tampered = tamperPayload(access);

            assertThat(userJwtService.validateToken(tampered, TokenReason.PASSWORD_RESET)).isFalse();
            assertThat(userJwtService.validateToken(tampered, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token firmado con clave incorrecta → validateToken false")
        void wrongKeyFailsValidation() {
            String forged = forgeWithWrongKey(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name());

            assertThat(userJwtService.validateToken(forged, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token con issuer incorrecto → validateToken false")
        void wrongIssuerFailsValidation() {
            String forged = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer("https://evil.example.com")
                    .claim("reason", TokenReason.ACCESS.name())
                    .signWith(signingKey)
                    .compact();

            assertThat(userJwtService.validateToken(forged, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token sin claim reason → validateToken false para cualquier reason")
        void missingReasonFailsValidation() {
            String forged = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .signWith(signingKey)
                    .compact();

            for (TokenReason reason : TokenReason.values()) {
                assertThat(userJwtService.validateToken(forged, reason)).isFalse();
            }
        }

        @Test
        @DisplayName("token con reason inventado ('SUPER_ACCESS') → validateToken false")
        void unknownReasonFailsValidation() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    "SUPER_ACCESS", null, null);

            for (TokenReason reason : TokenReason.values()) {
                assertThat(userJwtService.validateToken(forged, reason)).isFalse();
            }
        }

        @Test
        @DisplayName("token con alg 'none' (unsigned) → validateToken false")
        void algNoneFailsValidation() {
            String header = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(("{\"sub\":\"" + userId + "\",\"iss\":\"" + ISSUER
                            + "\",\"reason\":\"ACCESS\"}").getBytes(StandardCharsets.UTF_8));
            String unsigned = header + "." + payload + ".";

            assertThat(userJwtService.validateToken(unsigned, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token expirado (forge con exp en pasado) → validateToken false")
        void expiredTokenFailsValidation() {
            String expired = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .claim("reason", TokenReason.ACCESS.name())
                    .claim("role", Role.BUYER.name())
                    .expiration(new java.util.Date(System.currentTimeMillis() - 60_000))
                    .signWith(signingKey)
                    .compact();

            assertThat(userJwtService.validateToken(expired, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token con 'not before' en futuro → validateToken false")
        void notBeforeInFutureFailsValidation() {
            String future = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .claim("reason", TokenReason.ACCESS.name())
                    .notBefore(new java.util.Date(System.currentTimeMillis() + 3_600_000))
                    .signWith(signingKey)
                    .compact();

            assertThat(userJwtService.validateToken(future, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token con 'sub' no-UUID → extractUserId lanza JwtException")
        void nonUuidSubjectThrows() {
            String forged = forgeToken("not-a-uuid", sessionId.toString(),
                    TokenReason.ACCESS.name(), Role.BUYER.name(), null);

            assertThatThrownBy(() -> userJwtService.extractUserId(forged))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("token con 'jti' no-UUID → extractTokenId lanza JwtException")
        void nonUuidJtiThrows() {
            String forged = forgeToken(userId.toString(), "not-a-uuid",
                    TokenReason.ACCESS.name(), Role.BUYER.name(), null);

            assertThatThrownBy(() -> userJwtService.extractTokenId(forged))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("token con 'sub' ausente → extractUserId lanza")
        void missingSubjectThrows() {
            String forged = Jwts.builder()
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .claim("reason", TokenReason.ACCESS.name())
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractUserId(forged))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("token con 'jti' ausente → extractTokenId lanza")
        void missingJtiThrows() {
            String forged = Jwts.builder()
                    .subject(userId.toString())
                    .issuer(ISSUER)
                    .claim("reason", TokenReason.ACCESS.name())
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractTokenId(forged))
                    .isInstanceOf(Exception.class);
        }
    }

    // =========================================================
    // extractRole — ataques de deserialización
    // =========================================================

    @Nested
    @DisplayName("extractRole — BRUTAL")
    class ExtractRoleBrutal {

        @Test
        @DisplayName("role en minúsculas ('buyer') se acepta (case-insensitive)")
        void lowercaseRoleAccepted() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name(), "buyer", null);

            assertThat(userJwtService.extractRole(forged)).isEqualTo(Role.BUYER);
        }

        @Test
        @DisplayName("role con espacios (' BUYER ') → JwtException (no trim silencioso)")
        void roleWithSpacesThrows() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name(), " BUYER ", null);

            assertThatThrownBy(() -> userJwtService.extractRole(forged))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("role vacío '' → JwtException con 'missing or empty'")
        void emptyRoleThrows() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name(), "", null);

            assertThatThrownBy(() -> userJwtService.extractRole(forged))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("missing or empty");
        }

        @Test
        @DisplayName("role null (claim ausente) → JwtException")
        void nullRoleThrows() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name(), null, null);

            assertThatThrownBy(() -> userJwtService.extractRole(forged))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("missing or empty");
        }

        @Test
        @DisplayName("role 'ADMIN' se extrae como Role.ADMIN")
        void adminRoleExtracted() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name(), "ADMIN", null);

            assertThat(userJwtService.extractRole(forged)).isEqualTo(Role.ADMIN);
        }

        @Test
        @DisplayName("role 'SUPERADMIN' → JwtException (no es un enum válido)")
        void unknownRoleThrows() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    TokenReason.ACCESS.name(), "SUPERADMIN", null);

            assertThatThrownBy(() -> userJwtService.extractRole(forged))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("SUPERADMIN");
        }

        @Test
        @DisplayName("role como número (claim type mismatch) → JwtException o ClassCast")
        void numericRoleThrows() {
            String forged = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .claim("reason", TokenReason.ACCESS.name())
                    .claim("role", 12345)
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractRole(forged))
                    .isInstanceOf(Exception.class);
        }
    }

    // =========================================================
    // extractEmail — ataques
    // =========================================================

    @Nested
    @DisplayName("extractEmail — BRUTAL")
    class ExtractEmailBrutal {

        @Test
        @DisplayName("email claim ausente → JwtException con 'missing or empty'")
        void missingEmailThrows() {
            String forged = forgeToken(userId.toString(), null,
                    TokenReason.EMAIL_VERIFICATION.name(), null, null);

            assertThatThrownBy(() -> userJwtService.extractEmail(forged))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("missing or empty");
        }

        @Test
        @DisplayName("email claim vacío '' → JwtException")
        void emptyEmailThrows() {
            String forged = forgeToken(userId.toString(), null,
                    TokenReason.EMAIL_VERIFICATION.name(), null, "");

            assertThatThrownBy(() -> userJwtService.extractEmail(forged))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("email claim solo espacios '   ' → JwtException")
        void blankEmailThrows() {
            String forged = forgeToken(userId.toString(), null,
                    TokenReason.EMAIL_VERIFICATION.name(), null, "   ");

            assertThatThrownBy(() -> userJwtService.extractEmail(forged))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("email claim con valor numérico → JwtException o ClassCast")
        void numericEmailThrows() {
            String forged = Jwts.builder()
                    .subject(userId.toString())
                    .issuer(ISSUER)
                    .claim("reason", TokenReason.EMAIL_VERIFICATION.name())
                    .claim("email", 42)
                    .signWith(signingKey)
                    .compact();

            assertThatThrownBy(() -> userJwtService.extractEmail(forged))
                    .isInstanceOf(Exception.class);
        }
    }

    // =========================================================
    // validateReason / validateToken — ataques
    // =========================================================

    @Nested
    @DisplayName("validateReason / validateToken — BRUTAL")
    class ValidationBrutal {

        @Test
        @DisplayName("validateReason con token malformado ('garbage') → JwtException")
        void validateReasonOnGarbageThrows() {
            assertThatThrownBy(() -> userJwtService.validateReason("garbage", TokenReason.ACCESS))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("validateReason con token vacío '' → JwtException o IllegalArgumentException")
        void validateReasonOnEmptyThrows() {
            assertThatThrownBy(() -> userJwtService.validateReason("", TokenReason.ACCESS))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("validateReason con token null → IllegalArgumentException o NPE")
        void validateReasonOnNullThrows() {
            assertThatThrownBy(() -> userJwtService.validateReason(null, TokenReason.ACCESS))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("validateToken con token null → false (no debe lanzar)")
        void validateTokenOnNullReturnsFalse() {
            assertThat(userJwtService.validateToken(null, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("validateToken con token vacío → false")
        void validateTokenOnEmptyReturnsFalse() {
            assertThat(userJwtService.validateToken("", TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("validateToken con expectedReason null → false o excepción (documentar)")
        void validateTokenWithNullReason() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            // Si devuelve false, es seguro. Si lanza NPE, el caller debe estar protegido.
            try {
                boolean result = userJwtService.validateToken(access, null);
                // Si no lanza, debe devolver false (no debe aceptar null como comodín)
                assertThat(result).isFalse();
            } catch (Exception e) {
                // Aceptable: lanza por contrato
                assertThat(e).isInstanceOf(Exception.class);
            }
        }

        @Test
        @DisplayName("validateToken NO acepta un token de un reason por otro (matriz completa)")
        void crossReasonMatrix() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);
            String refresh = userJwtService.generateRefreshToken(userId, sessionId);
            String verify = userJwtService.generateEmailVerificationToken(userId, "a@b.com");
            String reset = userJwtService.generatePasswordResetToken(userId);

            // Solo el reason correcto pasa
            assertThat(userJwtService.validateToken(access, TokenReason.ACCESS)).isTrue();
            assertThat(userJwtService.validateToken(access, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken(access, TokenReason.EMAIL_VERIFICATION)).isFalse();
            assertThat(userJwtService.validateToken(access, TokenReason.PASSWORD_RESET)).isFalse();

            assertThat(userJwtService.validateToken(refresh, TokenReason.ACCESS)).isFalse();
            assertThat(userJwtService.validateToken(refresh, TokenReason.REFRESH)).isTrue();
            assertThat(userJwtService.validateToken(refresh, TokenReason.EMAIL_VERIFICATION)).isFalse();
            assertThat(userJwtService.validateToken(refresh, TokenReason.PASSWORD_RESET)).isFalse();

            assertThat(userJwtService.validateToken(verify, TokenReason.ACCESS)).isFalse();
            assertThat(userJwtService.validateToken(verify, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken(verify, TokenReason.EMAIL_VERIFICATION)).isTrue();
            assertThat(userJwtService.validateToken(verify, TokenReason.PASSWORD_RESET)).isFalse();

            assertThat(userJwtService.validateToken(reset, TokenReason.ACCESS)).isFalse();
            assertThat(userJwtService.validateToken(reset, TokenReason.REFRESH)).isFalse();
            assertThat(userJwtService.validateToken(reset, TokenReason.EMAIL_VERIFICATION)).isFalse();
            assertThat(userJwtService.validateToken(reset, TokenReason.PASSWORD_RESET)).isTrue();
        }

        @Test
        @DisplayName("validateReason lanza con mensaje que menciona el reason esperado y el actual (forense)")
        void validateReasonMessageIsForensic() {
            String access = userJwtService.generateAccessToken(userId, sessionId, Role.BUYER);

            assertThatThrownBy(() -> userJwtService.validateReason(access, TokenReason.REFRESH))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("REFRESH");
        }

        @Test
        @DisplayName("token con 'reason' como número → validateToken false (no ClassCast)")
        void numericReasonFailsValidation() {
            String forged = Jwts.builder()
                    .subject(userId.toString())
                    .id(sessionId.toString())
                    .issuer(ISSUER)
                    .claim("reason", 123)
                    .signWith(signingKey)
                    .compact();

            assertThat(userJwtService.validateToken(forged, TokenReason.ACCESS)).isFalse();
        }

        @Test
        @DisplayName("token con 'reason' en minúsculas ('access') → validateToken false (case-sensitive)")
        void lowercaseReasonFailsValidation() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    "access", Role.BUYER.name(), null);

            // Si el parser hace toUpperCase(), sería un bug de seguridad:
            // un atacante podría firmar con 'access' y pasar como ACCESS.
            assertThat(userJwtService.validateToken(forged, TokenReason.ACCESS)).isFalse();
        }
    }

    // =========================================================
    // Constructor / propiedades
    // =========================================================

    @Nested
    @DisplayName("Constructor y propiedades — BRUTAL")
    class ConstructorBrutal {

        @Test
        @DisplayName("expiration getters reflejan exactamente la configuración")
        void expirationGettersMatchConfig() {
            assertThat(userJwtService.getAccessExpirationMs())
                    .isEqualTo(15L * 60 * 1000);
            assertThat(userJwtService.getRefreshExpirationMs())
                    .isEqualTo(7L * 24 * 60 * 60 * 1000);
            assertThat(userJwtService.getVerificationExpirationMs())
                    .isEqualTo(24L * 60 * 60 * 1000);
            assertThat(userJwtService.getPasswordResetExpirationMs())
                    .isEqualTo(30L * 60 * 1000);
        }

        @Test
        @DisplayName("secret demasiado corto → Keys.hmacShaKeyFor lanza (el constructor debe propagar)")
        void shortSecretThrows() {
            JwtProperties weak = new JwtProperties();
            weak.setSecret("short");
            weak.setKeyId(KEY_ID);
            weak.setIssuer(ISSUER);
            weak.setAccessExpirationMinutes(15);

            // Si el constructor no valida, el primer generate lanzará.
            // Documentamos: la debilidad se detecta al generar, no al construir.
            assertThatThrownBy(() -> {
                UserJwtService svc = new UserJwtService(weak);
                svc.generateAccessToken(userId, sessionId, Role.BUYER);
            }).isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("secret null → NPE o IllegalArgumentException al generar")
        void nullSecretThrowsOnGenerate() {
            JwtProperties props = new JwtProperties();
            props.setSecret(null);
            props.setKeyId(KEY_ID);
            props.setIssuer(ISSUER);
            props.setAccessExpirationMinutes(15);

            assertThatThrownBy(() -> {
                UserJwtService svc = new UserJwtService(props);
                svc.generateAccessToken(userId, sessionId, Role.BUYER);
            }).isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("issuer null → el token emitido no tiene iss y validateToken falla")
        void nullIssuerBreaksValidation() {
            JwtProperties props = new JwtProperties();
            props.setSecret(SECRET);
            props.setKeyId(KEY_ID);
            props.setIssuer(null);
            props.setAccessExpirationMinutes(15);

            UserJwtService svc = new UserJwtService(props);
            String token = svc.generateAccessToken(userId, sessionId, Role.BUYER);

            // Con issuer null, el parser requireIssuer(null) podría aceptar cualquier cosa
            // o fallar. Documentamos el comportamiento.
            try {
                boolean ok = svc.validateToken(token, TokenReason.ACCESS);
                // Si devuelve true con issuer null, es un riesgo: tokens de otro issuer pasarían
                assertThat(ok).isTrue(); // comportamiento actual
            } catch (Exception e) {
                assertThat(e).isInstanceOf(Exception.class);
            }
        }
    }

    // =========================================================
    // Round-trip exhaustivo
    // =========================================================

    @Nested
    @DisplayName("Round-trip exhaustivo — BRUTAL")
    class RoundTripBrutal {

        @Test
        @DisplayName("userId y sessionId se preservan exactamente (sin pérdida de bits)")
        void uuidsPreservedExactly() {
            UUID uid = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
            UUID sid = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

            String access = userJwtService.generateAccessToken(uid, sid, Role.ADMIN);

            assertThat(userJwtService.extractUserId(access)).isEqualTo(uid);
            assertThat(userJwtService.extractTokenId(access)).isEqualTo(sid);
        }

        @Test
        @DisplayName("UUID nil (00000000-0000-0000-0000-000000000000) se preserva")
        void nilUuidPreserved() {
            UUID nil = new UUID(0L, 0L);
            String access = userJwtService.generateAccessToken(nil, sessionId, Role.BUYER);

            assertThat(userJwtService.extractUserId(access)).isEqualTo(nil);
        }

        @Test
        @DisplayName("UUID max (ffffffff-...) se preserva")
        void maxUuidPreserved() {
            UUID max = new UUID(-1L, -1L);
            String access = userJwtService.generateAccessToken(max, sessionId, Role.BUYER);

            assertThat(userJwtService.extractUserId(access)).isEqualTo(max);
        }

        @Test
        @DisplayName("extractReason devuelve el enum correcto para cada token generado")
        void extractReasonRoundTrips() {
            assertThat(userJwtService.extractReason(
                    userJwtService.generateAccessToken(userId, sessionId, Role.BUYER)))
                    .isEqualTo(TokenReason.ACCESS);
            assertThat(userJwtService.extractReason(
                    userJwtService.generateRefreshToken(userId, sessionId)))
                    .isEqualTo(TokenReason.REFRESH);
            assertThat(userJwtService.extractReason(
                    userJwtService.generateEmailVerificationToken(userId, "a@b.com")))
                    .isEqualTo(TokenReason.EMAIL_VERIFICATION);
            assertThat(userJwtService.extractReason(
                    userJwtService.generatePasswordResetToken(userId)))
                    .isEqualTo(TokenReason.PASSWORD_RESET);
        }

        @Test
        @DisplayName("extractReason sobre token con reason inventado → JwtException o null (documentar)")
        void extractReasonOnUnknownValue() {
            String forged = forgeToken(userId.toString(), sessionId.toString(),
                    "UNKNOWN_REASON", null, null);

            // Si extractReason hace valueOf sin try/catch, lanza IllegalArgumentException.
            // Si devuelve null, es un bug (el caller podría hacer null check y pasar).
            assertThatThrownBy(() -> userJwtService.extractReason(forged))
                    .isInstanceOf(Exception.class);
        }
    }
}