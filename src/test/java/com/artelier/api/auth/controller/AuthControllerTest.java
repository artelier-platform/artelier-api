package com.artelier.api.auth.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.auth.dto.request.GoogleLoginRequest;
import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RefreshTokenRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.security.CustomAccessDeniedHandler;
import com.artelier.api.auth.security.CustomAuthenticationEntryPoint;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.GlobalExceptionHandler;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.exception.UsernameAlreadyTakenException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@WithSecurity
@Import({GlobalExceptionHandler.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class})
@DisplayName("AuthController")
class AuthControllerTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private AuthService authService;

    private static final UUID USER_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
    private static final Instant T = Instant.parse("2026-11-05T18:00:00Z");

    private static UserProfileResponse profile() {
        UserEmailResponse email = new UserEmailResponse(
                UUID.randomUUID(), "gero@artelier.com", true, true, T, T);
        return new UserProfileResponse(
                USER_ID, "Geronimo01", "Geronimo", "Rodriguez",
                "+57", "3001234567", null,
                UserStatus.ACTIVE, Role.BUYER,
                List.of(email), T);
    }

    private static AuthResponse authResponse() {
        return AuthResponse.builder()
                .accessToken("access-token")
                .refreshToken("refresh-token")
                .tokenType("Bearer")
                .expiresIn(900)
                .user(profile())
                .build();
    }

    // =========================================================
    // POST /auth/login
    // =========================================================

    @Nested
    @DisplayName("POST /auth/login")
    class Login {

        @Test
        @DisplayName("200 – returns tokens, tokenType, expiresIn and the user profile, without sensitive data")
        void returnsTokensAndProfile() throws Exception {
            given(authService.login(any(LoginRequest.class))).willReturn(authResponse());

            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new LoginRequest("Geronimo01", "Str0ng-Passw0rd!"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                    .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"))
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.data.expiresIn").value(900))
                    .andExpect(jsonPath("$.data.user.username").value("Geronimo01"))
                    .andExpect(jsonPath("$.data.user.emails[0].email").value("gero@artelier.com"))
                    .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());
        }

        @Test
        @DisplayName("400 – invalid body is rejected before reaching the service")
        void invalidBody() throws Exception {
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"));

            verify(authService, never()).login(any());
        }

        @Test
        @DisplayName("400 – malformed JSON")
        void malformedJson() throws Exception {
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{not-json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid request body. Please check JSON format."));

            verify(authService, never()).login(any());
        }

        @Test
        @DisplayName("400 – too many failed attempts")
        void tooManyAttempts() throws Exception {
            given(authService.login(any(LoginRequest.class)))
                    .willThrow(ArtelierException.badRequest("Too many failed attempts"));

            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new LoginRequest("Geronimo01", "Str0ng-Passw0rd!"))))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("401 – invalid credentials")
        void invalidCredentials() throws Exception {
            given(authService.login(any(LoginRequest.class)))
                    .willThrow(ArtelierException.unauthorized("Invalid credentials"));

            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new LoginRequest("Geronimo01", "Str0ng-Passw0rd!"))))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspendedAccount() throws Exception {
            given(authService.login(any(LoginRequest.class)))
                    .willThrow(UserSuspendedException.of(USER_ID));

            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new LoginRequest("Geronimo01", "Str0ng-Passw0rd!"))))
                    .andExpect(status().isForbidden());
        }
    }

    // =========================================================
    // POST /auth/register
    // =========================================================

    @Nested
    @DisplayName("POST /auth/register")
    class Register {

        private RegisterRequest valid(String password) {
            return new RegisterRequest(
                    "Geronimo01", password,
                    "Geronimo", "Rodriguez",
                    "gero@artelier.com", "+57", "3001234567");
        }

        @Test
        @DisplayName("201 – creates the account and returns the user profile (no tokens)")
        void createsAccount() throws Exception {
            given(authService.register(any(RegisterRequest.class))).willReturn(profile());

            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(valid("Str0ng-Passw0rd!"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.username").value("Geronimo01"))
                    .andExpect(jsonPath("$.data.accessToken").doesNotExist())
                    .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
        }

        @Test
        @DisplayName("201 – password of exactly 72 characters is accepted")
        void password72() throws Exception {
            String password = "a".repeat(72);
            given(authService.register(any(RegisterRequest.class))).willReturn(profile());

            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(valid(password))))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("400 – invalid body is rejected before reaching the service")
        void invalidBody() throws Exception {
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());

            verify(authService, never()).register(any());
        }

        @Test
        @DisplayName("400 – malformed JSON")
        void malformedJson() throws Exception {
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{not-json"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("409 – username or email already in use")
        void conflict() throws Exception {
            given(authService.register(any(RegisterRequest.class)))
                    .willThrow(UsernameAlreadyTakenException.of("Geronimo01"));

            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(valid("Str0ng-Passw0rd!"))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Username is already taken."));
        }
    }

    // =========================================================
    // POST /auth/refresh
    // =========================================================

    @Nested
    @DisplayName("POST /auth/refresh")
    class Refresh {

        @Test
        @DisplayName("200 – returns the rotated token pair")
        void rotated() throws Exception {
            given(authService.refresh(anyString())).willReturn(authResponse());

            mockMvc.perform(post("/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("refresh-token-value"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                    .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"))
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"));
        }

        @Test
        @DisplayName("400 – missing refresh token")
        void missingRefresh() throws Exception {
            mockMvc.perform(post("/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());

            verify(authService, never()).refresh(anyString());
        }

        @Test
        @DisplayName("400 – blank refresh token")
        void blankRefresh() throws Exception {
            mockMvc.perform(post("/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("   "))))
                    .andExpect(status().isBadRequest());

            verify(authService, never()).refresh(anyString());
        }

        @Test
        @DisplayName("401 – invalid, expired, revoked or reused refresh token")
        void invalid() throws Exception {
            given(authService.refresh(anyString()))
                    .willThrow(ArtelierException.unauthorized("Invalid refresh token"));

            mockMvc.perform(post("/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("refresh-token-value"))))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("403 – suspended account cannot refresh")
        void suspended() throws Exception {
            given(authService.refresh(anyString()))
                    .willThrow(UserSuspendedException.of(USER_ID));

            mockMvc.perform(post("/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("refresh-token-value"))))
                    .andExpect(status().isForbidden());
        }
    }

    // =========================================================
    // POST /auth/logout
    // =========================================================

    @Nested
    @DisplayName("POST /auth/logout")
    class Logout {

        @Test
        @DisplayName("200 – logs out the session of that refresh token")
        void logsOut() throws Exception {
            mockMvc.perform(post("/auth/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("refresh-token-value"))))
                    .andExpect(status().isOk());

            verify(authService).logout("refresh-token-value");
        }

        @Test
        @DisplayName("400 – missing refresh token")
        void missingRefresh() throws Exception {
            mockMvc.perform(post("/auth/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());

            verify(authService, never()).logout(anyString());
        }

        @Test
        @DisplayName("400 – blank refresh token")
        void blankRefresh() throws Exception {
            mockMvc.perform(post("/auth/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("   "))))
                    .andExpect(status().isBadRequest());

            verify(authService, never()).logout(anyString());
        }

        @Test
        @DisplayName("401 – unknown refresh token")
        void unknown() throws Exception {
            willThrow(ArtelierException.unauthorized("Unknown refresh token"))
                    .given(authService).logout("refresh-token-value");

            mockMvc.perform(post("/auth/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RefreshTokenRequest("refresh-token-value"))))
                    .andExpect(status().isUnauthorized());
        }
    }

    // =========================================================
    // POST /auth/google
    // =========================================================

    @Nested
    @DisplayName("POST /auth/google")
    class GoogleLogin {

        private static final String VALID_ID_TOKEN = "eyJhbGciOiJSUzI1NiIsImtpZCI6IjEyMyJ9.payload.signature";

        @Test
        @DisplayName("200 – receives idToken and returns tokens, tokenType, expiresIn and user profile")
        void validIdTokenReturnsTokensAndProfile() throws Exception {
            given(authService.loginWithGoogle(any(GoogleLoginRequest.class))).willReturn(authResponse());

            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GoogleLoginRequest(VALID_ID_TOKEN))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Login successful"))
                    .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                    .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"))
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.data.expiresIn").value(900))
                    .andExpect(jsonPath("$.data.user.username").value("Geronimo01"))
                    .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());

            verify(authService).loginWithGoogle(new GoogleLoginRequest(VALID_ID_TOKEN));
        }

        @Test
        @DisplayName("400 – missing or blank idToken is rejected before reaching the service")
        void missingOrBlankIdToken() throws Exception {
            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"));

            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GoogleLoginRequest("   "))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"));

            verify(authService, never()).loginWithGoogle(any());
        }

        @Test
        @DisplayName("400 – malformed JSON")
        void malformedJson() throws Exception {
            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{not-json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid request body. Please check JSON format."));

            verify(authService, never()).loginWithGoogle(any());
        }

        @Test
        @DisplayName("401 – invalid, expired, mismatched aud or unverified Google ID token")
        void invalidGoogleToken() throws Exception {
            given(authService.loginWithGoogle(any(GoogleLoginRequest.class)))
                    .willThrow(ArtelierException.unauthorized("Invalid or unverified Google ID token"));

            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GoogleLoginRequest("bad-token"))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspendedAccount() throws Exception {
            given(authService.loginWithGoogle(any(GoogleLoginRequest.class)))
                    .willThrow(UserSuspendedException.of(USER_ID));

            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GoogleLoginRequest(VALID_ID_TOKEN))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("409 – unverified account already uses email or identity conflict")
        void emailConflict() throws Exception {
            given(authService.loginWithGoogle(any(GoogleLoginRequest.class)))
                    .willThrow(ArtelierException.conflict(
                            "An unverified account already uses this email. Verify your email before linking Google."));

            mockMvc.perform(post("/auth/google")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GoogleLoginRequest(VALID_ID_TOKEN))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false));
        }
    }
}