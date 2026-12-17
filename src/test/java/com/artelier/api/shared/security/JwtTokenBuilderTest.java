package com.artelier.api.shared.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.shared.exception.jwt.InvalidJwtSecretException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tokens are checked with the JWT library directly, not with JwtTokenParser,
 * so a bug in one class cannot hide a bug in the other.
 */
@DisplayName("JwtTokenBuilder")
class JwtTokenBuilderTest {

    private static final String SECRET = "test-secret-key-that-is-long-enough-for-testing-purposes-123456";
    private static final long EXPIRATION = 900_000L;
    private static final String ISSUER = "https://api.artelier.test";
    private static final String KEY_ID = "key-1";
    private static final String SUBJECT = "550e8400-e29b-41d4-a716-446655440000";
    private static final String TOKEN_ID = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    private static final TokenReason REASON = TokenReason.ACCESS;

    private static final SecretKey KEY = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    private static Jws<Claims> parse(String token) {
        return Jwts.parser().verifyWith(KEY).requireIssuer(ISSUER).build().parseSignedClaims(token);
    }

    private static Claims payloadOf(String token) {
        return parse(token).getPayload();
    }

    @Nested
    @DisplayName("full overload")
    class FullOverload {

        @Test
        @DisplayName("fills issuer, subject, id, key id and reason")
        void standardFields() {
            String token = JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID, new TokenSpec(SUBJECT, TOKEN_ID, REASON, null));

            Jws<Claims> jws = parse(token);

            assertThat(jws.getPayload().getIssuer()).isEqualTo(ISSUER);
            assertThat(jws.getPayload().getSubject()).isEqualTo(SUBJECT);
            assertThat(jws.getPayload().getId()).isEqualTo(TOKEN_ID);
            assertThat(jws.getHeader().getKeyId()).isEqualTo(KEY_ID);
            assertThat(jws.getPayload()).containsEntry("reason", REASON.name());
        }

        @ParameterizedTest(name = "reason {0}")
        @EnumSource(TokenReason.class)
        @DisplayName("the reason claim is written for every TokenReason")
        void reasonClaimIsWritten(TokenReason reason) {
            String token = JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID, new TokenSpec(SUBJECT, TOKEN_ID, reason, null));

            assertThat(payloadOf(token)).containsEntry("reason", reason.name());
        }

        @Test
        @DisplayName("is signed with HS256 for a 32..47 byte secret")
        void signedWithHs256() {
            String token = JwtTokenBuilder.generateToken(
                    "a".repeat(32), EXPIRATION, ISSUER, KEY_ID, new TokenSpec(SUBJECT, TOKEN_ID, REASON, null));

            SecretKey key = Keys.hmacShaKeyFor("a".repeat(32).getBytes(StandardCharsets.UTF_8));
            Jws<Claims> jws = Jwts.parser().verifyWith(key).build().parseSignedClaims(token);

            assertThat(jws.getHeader().getAlgorithm()).isEqualTo("HS256");
        }

        @Test
        @DisplayName("issuedAt is now and expiration is issuedAt + expirationMillis")
        void timestamps() {
            Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

            String token = JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID, new TokenSpec(SUBJECT, TOKEN_ID, REASON, null));

            Instant after = Instant.now();
            Claims claims = payloadOf(token);
            assertThat(claims.getIssuedAt().toInstant()).isBetween(before, after);
            assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime())
                    .isEqualTo(EXPIRATION);
        }

        @Test
        @DisplayName("custom claims go into the payload")
        void customClaims() {
            String token = JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID,
                    new TokenSpec(SUBJECT, TOKEN_ID, REASON, Map.of("role", "ADMIN", "tokenVersion", 3)));

            Claims claims = payloadOf(token);

            assertThat(claims)
                    .containsEntry("role", "ADMIN")
                    .containsEntry("tokenVersion", 3)
                    .containsEntry("sub", SUBJECT);
        }

        @Test
        @DisplayName("an empty claims map adds nothing extra")
        void emptyClaims() {
            String token = JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID, new TokenSpec(SUBJECT, TOKEN_ID, REASON, Map.of()));

            assertThat(payloadOf(token).keySet())
                    .containsExactlyInAnyOrder("iss", "sub", "jti", "iat", "exp", "reason");
        }

        @Test
        @DisplayName("a null spec is rejected")
        void nullSpecIsRejected() {
            assertThatThrownBy(() -> JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID, null))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("spec");
        }

        @Test
        @DisplayName("a null reason cannot be used to build a spec")
        void nullReasonIsRejected() {
            assertThatThrownBy(() -> new TokenSpec(SUBJECT, TOKEN_ID, null, null))
                    .isInstanceOf(NullArgumentException.class)
                    .hasMessageContaining("reason");
        }

        @ParameterizedTest(name = "keyId=[{0}] -> no kid header")
        @NullAndEmptySource
        @ValueSource(strings = {" ", "   "})
        @DisplayName("a null, empty or blank key id adds no kid header")
        void blankKeyId(String keyId) {
            String token = JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, keyId, new TokenSpec(SUBJECT, null, REASON, null));

            assertThat(parse(token).getHeader().getKeyId()).isNull();
        }

        @Test
        @DisplayName("a secret shorter than 32 bytes is rejected")
        void shortSecret() {
            TokenSpec spec = new TokenSpec(SUBJECT, TOKEN_ID, REASON, null);

            assertThatThrownBy(() -> JwtTokenBuilder.generateToken(
                    "too-short", EXPIRATION, ISSUER, KEY_ID, spec))
                    .isInstanceOf(InvalidJwtSecretException.class);
        }
    }

    @Nested
    @DisplayName("convenience overloads")
    class Overloads {

        @Test
        @DisplayName("without keyId: no kid header, but subject, jti and reason are present")
        void withoutKeyId() {
            Jws<Claims> jws = parse(JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, new TokenSpec(SUBJECT, TOKEN_ID, REASON, null)));

            assertThat(jws.getHeader().getKeyId()).isNull();
            assertThat(jws.getPayload())
                    .containsEntry("sub", SUBJECT)
                    .containsEntry("jti", TOKEN_ID)
                    .containsEntry("reason", REASON.name());
        }

        @Test
        @DisplayName("with keyId but no jti: kid and subject are set, no id")
        void withKeyId() {
            Jws<Claims> jws = parse(JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER, KEY_ID, new TokenSpec(SUBJECT, null, REASON, null)));

            assertThat(jws.getHeader().getKeyId()).isEqualTo(KEY_ID);
            assertThat(jws.getPayload())
                    .containsEntry("sub", SUBJECT)
                    .containsEntry("reason", REASON.name())
                    .doesNotContainKey("jti");
        }

        @Test
        @DisplayName("custom claims only: no kid and no jti")
        void withClaims() {
            Jws<Claims> jws = parse(JwtTokenBuilder.generateToken(
                    SECRET, EXPIRATION, ISSUER,
                    new TokenSpec(SUBJECT, null, REASON, Map.of("role", "BUYER"))));

            assertThat(jws.getHeader().getKeyId()).isNull();
            assertThat(jws.getPayload())
                    .containsEntry("role", "BUYER")
                    .containsEntry("reason", REASON.name())
                    .doesNotContainKey("jti");
        }
    }

    @Nested
    @DisplayName("instance constructors")
    class Constructors {

        @Test
        @DisplayName("accept a valid secret, with or without an explicit charset")
        void valid() {
            assertThat(new JwtTokenBuilder(SECRET, EXPIRATION, ISSUER).getExpirationMillis())
                    .isEqualTo(EXPIRATION);
            assertThat(new JwtTokenBuilder(SECRET, StandardCharsets.UTF_8, EXPIRATION, ISSUER)
                    .getExpirationMillis())
                    .isEqualTo(EXPIRATION);
        }

        @Test
        @DisplayName("reject a secret shorter than 32 bytes")
        void shortSecret() {
            assertThatThrownBy(() -> new JwtTokenBuilder("too-short", EXPIRATION, ISSUER))
                    .isInstanceOf(InvalidJwtSecretException.class);
            assertThatThrownBy(() ->
                    new JwtTokenBuilder("too-short", StandardCharsets.UTF_8, EXPIRATION, ISSUER))
                    .isInstanceOf(InvalidJwtSecretException.class);
        }
    }
}