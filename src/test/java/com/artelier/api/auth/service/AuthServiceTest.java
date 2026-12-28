package com.artelier.api.auth.service;

import com.artelier.api.auth.dto.request.GoogleLoginRequest;
import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.entity.UserIdentity;
import com.artelier.api.auth.entity.UserSession;
import com.artelier.api.auth.enums.SessionRevocationReason;
import com.artelier.api.auth.model.GoogleTokenClaims;
import com.artelier.api.auth.model.IssuedSession;
import com.artelier.api.auth.repository.UserIdentityRepository;
import com.artelier.api.auth.security.GoogleIdTokenVerifier;
import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.auth.service.impl.AuthServiceImpl;
import com.artelier.api.auth.service.impl.LoginAttemptServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.mapper.UserMapper;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.UserEmailService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthService")
class AuthServiceTest {

    private static final String PASSWORD = "StrongPass123";
    private static final String ENCODED_PASSWORD = "encoded";
    private static final long EXPIRATION_MS = 900_000L;
    private static final String DEFAULT_USERNAME = "Geronimo01";

    private static final String FIRST_NAME = "Geronimo";
    private static final String LAST_NAME = "Rodriguez";
    private static final String EMAIL = "geronimo@example.com";
    private static final String PHONE_COUNTRY_CODE = "+57";
    private static final String PHONE_NUMBER = "3001234567";

    @Mock private UserRepository userRepository;
    @Mock private UserEmailService userEmailService;
    @Mock private UserSessionService userSessionService;
    @Mock private UserJwtService userJwtService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private LoginAttemptServiceImpl loginAttemptService;
    @Mock private UserMapper userMapper;
    @Mock private GoogleIdTokenVerifier googleIdTokenVerifier;
    @Mock private UserIdentityRepository userIdentityRepository;

    @InjectMocks private AuthServiceImpl authService;

    // =========================================================
    // Fixtures
    // =========================================================

    private static User userWithStatus(UserStatus status) {
        return User.builder()
                .id(UUID.randomUUID())
                .username(DEFAULT_USERNAME)
                .passwordHash("hashed")
                .firstName(FIRST_NAME)
                .lastName(LAST_NAME)
                .phoneCountryCode(PHONE_COUNTRY_CODE)
                .phoneNumber(PHONE_NUMBER)
                .role(Role.BUYER)
                .status(status)
                .build();
    }

    private static UserProfileResponse profileOf(User u) {
        return new UserProfileResponse(
                u.getId(), u.getUsername(), u.getFirstName(), u.getLastName(),
                u.getPhoneCountryCode(), u.getPhoneNumber(), null,
                u.getStatus(), u.getRole(), List.of(), null);
    }

    private static UserSession sessionOf(User user) {
        return UserSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .refreshTokenHash("hash")
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
    }

    private static IssuedSession issuedFor(User user, String refreshToken) {
        return new IssuedSession(sessionOf(user), refreshToken);
    }

    private static RegisterRequest registerRequest(String username) {
        return new RegisterRequest(username, PASSWORD, FIRST_NAME, LAST_NAME,
                EMAIL, PHONE_COUNTRY_CODE, PHONE_NUMBER);
    }

    /** Stubs what turns an issued session into an AuthResponse. */
    private void stubTokens(User user, IssuedSession issued) {
        when(userJwtService.generateAccessToken(user.getId(), issued.session().getId(), user.getRole()))
                .thenReturn("access-token");
        when(userJwtService.getAccessExpirationMs()).thenReturn(EXPIRATION_MS);
        when(userMapper.toProfileResponse(user)).thenReturn(profileOf(user));
    }

    /**
     * userMapper is a mock: without this stub, toEntity returns null and the service ends up
     * calling saveAndFlush(null), which breaks the strict stubs of the repository.
     * The arguments are exact on purpose: if the service passed another role or status,
     * the stub would not match and the test would fail.
     */
    private void stubToEntity(RegisterRequest request) {
        when(userMapper.toEntity(request, AuthServiceTest.ENCODED_PASSWORD, Role.BUYER, UserStatus.PENDING_VERIFICATION))
                .thenAnswer(inv -> User.builder()
                        .username(request.username())
                        .passwordHash(inv.getArgument(1))
                        .firstName(FIRST_NAME)
                        .lastName(LAST_NAME)
                        .phoneCountryCode(PHONE_COUNTRY_CODE)
                        .phoneNumber(PHONE_NUMBER)
                        .role(inv.getArgument(2))
                        .status(inv.getArgument(3))
                        .build());
    }

    /** The repository lookup is case-insensitive; the test must not depend on how the service normalizes. */
    private static String sameUsername() {
        return argThat(AuthServiceTest.DEFAULT_USERNAME::equalsIgnoreCase);
    }

    private static void assertStatus(Runnable action, HttpStatus expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ArtelierException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(expected));
    }

    // =========================================================
    // register
    // =========================================================

    @Nested
    @DisplayName("register")
    class Register {

        @Test
        @DisplayName("creates a PENDING_VERIFICATION BUYER and adds the email, in that order; no session is opened")
        void createsUserEmailAndSession() {
            UUID userId = UUID.randomUUID();
            RegisterRequest request = registerRequest(DEFAULT_USERNAME);

            when(userRepository.existsByUsernameIgnoreCase(DEFAULT_USERNAME)).thenReturn(false);
            when(passwordEncoder.encode(PASSWORD)).thenReturn(ENCODED_PASSWORD);
            stubToEntity(request);
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(userId);
                return u;
            });
            when(userMapper.toProfileResponse(any(User.class)))
                    .thenAnswer(inv -> profileOf(inv.getArgument(0)));

            UserProfileResponse response = authService.register(request);

            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(userRepository).saveAndFlush(saved.capture());
            User user = saved.getValue();
            assertThat(user.getUsername()).isEqualTo(DEFAULT_USERNAME); // as typed
            assertThat(user.getPasswordHash()).isEqualTo(ENCODED_PASSWORD);
            assertThat(user.getFirstName()).isEqualTo(FIRST_NAME);
            assertThat(user.getLastName()).isEqualTo(LAST_NAME);
            assertThat(user.getPhoneCountryCode()).isEqualTo(PHONE_COUNTRY_CODE);
            assertThat(user.getPhoneNumber()).isEqualTo(PHONE_NUMBER);
            assertThat(user.getRole()).isEqualTo(Role.BUYER);
            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);

            assertThat(response).isEqualTo(profileOf(user));

            // The email FK needs the user persisted first.
            InOrder order = inOrder(userRepository, userEmailService);
            order.verify(userRepository).saveAndFlush(any(User.class));
            order.verify(userEmailService).addEmail(userId, EMAIL);

            // Register returns the profile only; the client signs in afterward.
            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("409 – username taken, ignoring case (MimiRandomS exists, mimirandoms is rejected)")
        void duplicateUsernameIgnoringCase() {
            when(userRepository.existsByUsernameIgnoreCase("mimirandoms")).thenReturn(true);

            assertStatus(() -> authService.register(registerRequest("mimirandoms")),
                    HttpStatus.CONFLICT);

            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(passwordEncoder, userEmailService, userSessionService, userJwtService);
        }

        @Test
        @DisplayName("409 – concurrent registration: the DB unique constraint wins the race")
        void raceOnUniqueConstraint() {
            RegisterRequest request = registerRequest(DEFAULT_USERNAME);

            when(userRepository.existsByUsernameIgnoreCase(DEFAULT_USERNAME)).thenReturn(false);
            when(passwordEncoder.encode(PASSWORD)).thenReturn(ENCODED_PASSWORD);
            stubToEntity(request);
            when(userRepository.saveAndFlush(any(User.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_users_username_lower"));

            assertStatus(() -> authService.register(request), HttpStatus.CONFLICT);

            verifyNoInteractions(userEmailService, userSessionService, userJwtService);
        }

        @Test
        @DisplayName("409 – email already used: no session and no tokens are issued")
        void emailAlreadyUsed() {
            UUID userId = UUID.randomUUID();
            RegisterRequest request = registerRequest(DEFAULT_USERNAME);

            when(userRepository.existsByUsernameIgnoreCase(DEFAULT_USERNAME)).thenReturn(false);
            when(passwordEncoder.encode(PASSWORD)).thenReturn(ENCODED_PASSWORD);
            stubToEntity(request);
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(userId);
                return u;
            });
            doThrow(ArtelierException.conflict("Email already in use"))
                    .when(userEmailService).addEmail(userId, EMAIL);

            assertStatus(() -> authService.register(request), HttpStatus.CONFLICT);

            verifyNoInteractions(userSessionService, userJwtService);
        }
    }

    // =========================================================
    // login
    // =========================================================

    @Nested
    @DisplayName("login")
    class Login {

        @ParameterizedTest(name = "by username, account {0}")
        @EnumSource(value = UserStatus.class, names = {"ACTIVE", "PENDING_VERIFICATION"})
        @DisplayName("accounts that may sign in: ACTIVE and PENDING_VERIFICATION")
        void loginByUsername(UserStatus status) {
            User user = userWithStatus(status);
            IssuedSession issued = issuedFor(user, "refresh-1");

            // The attempts key is lowercase so MimiRandomS / mimirandoms share one bucket.
            when(loginAttemptService.tryConsume("geronimo01")).thenReturn(true);
            when(userRepository.findByUsernameIgnoreCase(sameUsername())).thenReturn(Optional.of(user));
            when(passwordEncoder.matches(PASSWORD, "hashed")).thenReturn(true);
            when(userSessionService.create(user)).thenReturn(issued);
            stubTokens(user, issued);

            AuthResponse response = authService.login(new LoginRequest(DEFAULT_USERNAME, PASSWORD));

            assertThat(response.accessToken()).isEqualTo("access-token");
            assertThat(response.refreshToken()).isEqualTo("refresh-1");
            assertThat(response.tokenType()).isEqualTo("Bearer");
            assertThat(response.expiresIn()).isEqualTo(900L);
            assertThat(response.user()).isEqualTo(profileOf(user));
            verify(loginAttemptService).reset("geronimo01");
        }

        @Test
        @DisplayName("by verified email (identifier contains '@'), normalized to lowercase")
        void loginByVerifiedEmail() {
            User user = userWithStatus(UserStatus.ACTIVE);
            IssuedSession issued = issuedFor(user, "refresh-1");

            when(loginAttemptService.tryConsume("geronimo@example.com")).thenReturn(true);
            when(userEmailService.findVerifiedOwner("geronimo@example.com"))
                    .thenReturn(Optional.of(user));
            when(passwordEncoder.matches(PASSWORD, "hashed")).thenReturn(true);
            when(userSessionService.create(user)).thenReturn(issued);
            stubTokens(user, issued);

            AuthResponse response = authService.login(
                    new LoginRequest("Geronimo@Example.COM", PASSWORD));

            assertThat(response.accessToken()).isEqualTo("access-token");
            verify(userRepository, never()).findByUsernameIgnoreCase(any());
            verify(loginAttemptService).reset("geronimo@example.com");
        }

        @Test
        @DisplayName("401 – pending or unknown email gets the same error as a wrong password")
        void unverifiedOrUnknownEmail() {
            when(loginAttemptService.tryConsume("pending@example.com")).thenReturn(true);
            when(userEmailService.findVerifiedOwner("pending@example.com"))
                    .thenReturn(Optional.empty());

            assertStatus(() -> authService.login(new LoginRequest("pending@example.com", PASSWORD)),
                    HttpStatus.UNAUTHORIZED);

            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("401 – unknown username gets the same error as a wrong password")
        void unknownUsername() {
            when(loginAttemptService.tryConsume("ghost")).thenReturn(true);
            when(userRepository.findByUsernameIgnoreCase("ghost")).thenReturn(Optional.empty());

            assertStatus(() -> authService.login(new LoginRequest("ghost", PASSWORD)),
                    HttpStatus.UNAUTHORIZED);

            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("401 – wrong password: no session and the attempts are not reset")
        void wrongPassword() {
            User user = userWithStatus(UserStatus.ACTIVE);
            when(loginAttemptService.tryConsume("geronimo01")).thenReturn(true);
            when(userRepository.findByUsernameIgnoreCase(sameUsername())).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("wrong-password", "hashed")).thenReturn(false);

            assertStatus(() -> authService.login(new LoginRequest(DEFAULT_USERNAME, "wrong-password")),
                    HttpStatus.UNAUTHORIZED);

            verify(loginAttemptService, never()).reset(any());
            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("403 – suspended account with the correct password")
        void suspendedWithCorrectPassword() {
            User user = userWithStatus(UserStatus.SUSPENDED);
            when(loginAttemptService.tryConsume("geronimo01")).thenReturn(true);
            when(userRepository.findByUsernameIgnoreCase(sameUsername())).thenReturn(Optional.of(user));
            when(passwordEncoder.matches(PASSWORD, "hashed")).thenReturn(true);

            assertStatus(() -> authService.login(new LoginRequest(DEFAULT_USERNAME, PASSWORD)),
                    HttpStatus.FORBIDDEN);

            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("401 – suspended account with a wrong password does not reveal the suspension")
        void suspendedWithWrongPassword() {
            User user = userWithStatus(UserStatus.SUSPENDED);
            when(loginAttemptService.tryConsume("geronimo01")).thenReturn(true);
            when(userRepository.findByUsernameIgnoreCase(sameUsername())).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("wrong-password", "hashed")).thenReturn(false);

            assertStatus(() -> authService.login(new LoginRequest(DEFAULT_USERNAME, "wrong-password")),
                    HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("429 – rate limit exceeded: nothing else is touched")
        void rateLimited() {
            when(loginAttemptService.tryConsume("geronimo01")).thenReturn(false);

            assertStatus(() -> authService.login(new LoginRequest(DEFAULT_USERNAME, PASSWORD)),
                    HttpStatus.TOO_MANY_REQUESTS);

            verifyNoInteractions(userRepository, userEmailService, passwordEncoder,
                    userSessionService, userJwtService);
        }
    }

    // =========================================================
    // refresh
    // =========================================================

    @Nested
    @DisplayName("refresh")
    class Refresh {

        @Test
        @DisplayName("rotates the session and returns a new token pair")
        void rotatesSession() {
            User user = userWithStatus(UserStatus.ACTIVE);
            IssuedSession rotated = issuedFor(user, "new-refresh");
            when(userSessionService.rotate("old-refresh")).thenReturn(rotated);
            stubTokens(user, rotated);

            AuthResponse response = authService.refresh("old-refresh");

            assertThat(response.accessToken()).isEqualTo("access-token");
            assertThat(response.refreshToken()).isEqualTo("new-refresh");
            assertThat(response.tokenType()).isEqualTo("Bearer");
            assertThat(response.expiresIn()).isEqualTo(900L);
            assertThat(response.user()).isEqualTo(profileOf(user));
        }

        @Test
        @DisplayName("403 – suspended account does not get an access token")
        void suspendedAccount() {
            User user = userWithStatus(UserStatus.SUSPENDED);
            when(userSessionService.rotate("old-refresh")).thenReturn(issuedFor(user, "new-refresh"));

            assertStatus(() -> authService.refresh("old-refresh"), HttpStatus.FORBIDDEN);

            verifyNoInteractions(userJwtService);
        }

        @Test
        @DisplayName("401 – invalid, expired, revoked or reused token is propagated")
        void invalidToken() {
            when(userSessionService.rotate("bad"))
                    .thenThrow(ArtelierException.unauthorized("Invalid refresh token"));

            assertStatus(() -> authService.refresh("bad"), HttpStatus.UNAUTHORIZED);

            verifyNoInteractions(userJwtService);
        }
    }

    // =========================================================
    // logout
    // =========================================================

    @Nested
    @DisplayName("logout")
    class Logout {

        @Test
        @DisplayName("revokes only the session of that refresh token (USER_LOGOUT)")
        void revokesSession() {
            authService.logout("refresh-token");

            verify(userSessionService).revoke("refresh-token", SessionRevocationReason.USER_LOGOUT);
        }

        @Test
        @DisplayName("401 – unknown token is propagated")
        void invalidToken() {
            doThrow(ArtelierException.unauthorized("Invalid refresh token"))
                    .when(userSessionService).revoke("bad", SessionRevocationReason.USER_LOGOUT);

            assertStatus(() -> authService.logout("bad"), HttpStatus.UNAUTHORIZED);
        }
    }

    // =========================================================
    // loginWithGoogle
    // =========================================================

    @Nested
    @DisplayName("loginWithGoogle")
    class LoginWithGoogle {

        private static final String RAW_ID_TOKEN = "google-id-token";
        private static final String GOOGLE_SUB = "google-sub-123456";

        private static GoogleTokenClaims claims() {
            return claims(true, FIRST_NAME, LAST_NAME, "Geronimo Rodriguez");
        }

        private static GoogleTokenClaims claims(
                boolean emailVerified, String givenName, String familyName, String fullName) {
            return new GoogleTokenClaims(
                    GOOGLE_SUB,
                    EMAIL,
                    emailVerified,
                    fullName,
                    givenName,
                    familyName
            );
        }

        @Test
        @DisplayName("401 – verifier rejects invalid, expired, mismatched aud or unverified token")
        void verifierRejectsToken() {
            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN))
                    .thenThrow(ArtelierException.unauthorized("Invalid or expired Google ID token"));

            assertStatus(() -> authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN)),
                    HttpStatus.UNAUTHORIZED);

            verifyNoInteractions(userIdentityRepository, userEmailService, userRepository,
                    userSessionService, userJwtService);
        }

        @Test
        @DisplayName("401 – unverified Google email is rejected before linking or provisioning")
        void unverifiedGoogleEmailRejected() {
            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN))
                    .thenReturn(claims(false, FIRST_NAME, LAST_NAME, "Geronimo Rodriguez"));
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());

            assertStatus(() -> authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN)),
                    HttpStatus.UNAUTHORIZED);

            verify(userIdentityRepository, never()).saveAndFlush(any());
            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("200 – existing Google identity resolves user and issues session")
        void existingIdentitySignsIn() {
            User user = userWithStatus(UserStatus.ACTIVE);
            UserIdentity identity = UserIdentity.builder()
                    .id(UUID.randomUUID())
                    .user(user)
                    .provider("google")
                    .providerSubject(GOOGLE_SUB)
                    .build();
            IssuedSession issued = issuedFor(user, "refresh-google");

            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.of(identity));
            when(userSessionService.create(user)).thenReturn(issued);
            stubTokens(user, issued);

            AuthResponse response = authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN));

            assertThat(response.accessToken()).isEqualTo("access-token");
            assertThat(response.refreshToken()).isEqualTo("refresh-google");
            verifyNoInteractions(userEmailService, userRepository);
        }

        @Test
        @DisplayName("200 – verified email owner exists: links Google identity and issues session")
        void linksVerifiedExistingUser() {
            User user = userWithStatus(UserStatus.ACTIVE);
            IssuedSession issued = issuedFor(user, "refresh-linked");

            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());
            when(userEmailService.findVerifiedOwner(EMAIL)).thenReturn(Optional.of(user));
            when(userSessionService.create(user)).thenReturn(issued);
            stubTokens(user, issued);

            AuthResponse response = authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN));

            assertThat(response.accessToken()).isEqualTo("access-token");
            verify(userIdentityRepository).saveAndFlush(argThat(id ->
                    "google".equals(id.getProvider())
                            && GOOGLE_SUB.equals(id.getProviderSubject())
                            && id.getUser().equals(user)));
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("409 – concurrent identity linking triggers DataIntegrityViolationException")
        void linkIdentityConflict() {
            User user = userWithStatus(UserStatus.ACTIVE);

            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());
            when(userEmailService.findVerifiedOwner(EMAIL)).thenReturn(Optional.of(user));
            when(userIdentityRepository.saveAndFlush(any(UserIdentity.class)))
                    .thenThrow(new DataIntegrityViolationException("uq_user_identities_provider_subject"));

            assertStatus(() -> authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN)),
                    HttpStatus.CONFLICT);

            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("409 – unverified account already uses email: rejects linking")
        void unverifiedEmailConflict() {
            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());
            when(userEmailService.findVerifiedOwner(EMAIL)).thenReturn(Optional.empty());
            when(userEmailService.existsByEmail(EMAIL)).thenReturn(true);

            assertStatus(() -> authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN)),
                    HttpStatus.CONFLICT);

            verify(userRepository, never()).saveAndFlush(any());
            verify(userIdentityRepository, never()).saveAndFlush(any());
            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("200 – new Google user: provisions ACTIVE BUYER, adds verified email, links identity")
        void provisionsNewGoogleUser() {
            UUID newUserId = UUID.randomUUID();
            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());
            when(userEmailService.findVerifiedOwner(EMAIL)).thenReturn(Optional.empty());
            when(userEmailService.existsByEmail(EMAIL)).thenReturn(false);
            when(userRepository.existsByUsernameIgnoreCase("GeronimoRodriguez")).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(newUserId);
                return u;
            });

            User createdUser = User.builder()
                    .id(newUserId)
                    .username("GeronimoRodriguez")
                    .firstName(FIRST_NAME)
                    .lastName(LAST_NAME)
                    .role(Role.BUYER)
                    .status(UserStatus.ACTIVE)
                    .build();
            IssuedSession issued = issuedFor(createdUser, "refresh-new");
            when(userSessionService.create(any(User.class))).thenReturn(issued);
            when(userJwtService.generateAccessToken(eq(newUserId), any(), eq(Role.BUYER)))
                    .thenReturn("access-token");
            when(userJwtService.getAccessExpirationMs()).thenReturn(EXPIRATION_MS);
            when(userMapper.toProfileResponse(any(User.class)))
                    .thenAnswer(inv -> profileOf(inv.getArgument(0)));

            AuthResponse response = authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN));

            assertThat(response.accessToken()).isEqualTo("access-token");
            assertThat(response.refreshToken()).isEqualTo("refresh-new");

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).saveAndFlush(userCaptor.capture());
            assertThat(userCaptor.getValue().getUsername()).isEqualTo("GeronimoRodriguez");
            assertThat(userCaptor.getValue().getPasswordHash()).isNull();
            assertThat(userCaptor.getValue().getPhoneCountryCode()).isNull();
            assertThat(userCaptor.getValue().getPhoneNumber()).isNull();
            assertThat(userCaptor.getValue().getRole()).isEqualTo(Role.BUYER);
            assertThat(userCaptor.getValue().getStatus()).isEqualTo(UserStatus.ACTIVE);

            verify(userEmailService).addVerifiedPrimaryEmail(newUserId, EMAIL);
            verify(userIdentityRepository).saveAndFlush(argThat(id ->
                    "google".equals(id.getProvider())
                            && GOOGLE_SUB.equals(id.getProviderSubject())
                            && newUserId.equals(id.getUser().getId())));
        }

        @Test
        @DisplayName("200 – retries username candidates on collision and falls back when names are blank")
        void retriesUsernameAndUsesFallback() {
            UUID newUserId = UUID.randomUUID();
            GoogleTokenClaims blankNames = claims(true, null, null, " ");

            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(blankNames);
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());
            when(userEmailService.findVerifiedOwner(EMAIL)).thenReturn(Optional.empty());
            when(userEmailService.existsByEmail(EMAIL)).thenReturn(false);
            when(userRepository.existsByUsernameIgnoreCase(anyString())).thenReturn(true);
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(newUserId);
                return u;
            });

            User createdUser = User.builder()
                    .id(newUserId)
                    .username("u_googlesub123456")
                    .firstName("User")
                    .lastName("Google")
                    .role(Role.BUYER)
                    .status(UserStatus.ACTIVE)
                    .build();
            IssuedSession issued = issuedFor(createdUser, "refresh-fallback");
            when(userSessionService.create(any(User.class))).thenReturn(issued);
            when(userJwtService.generateAccessToken(eq(newUserId), any(), eq(Role.BUYER)))
                    .thenReturn("access-token");
            when(userJwtService.getAccessExpirationMs()).thenReturn(EXPIRATION_MS);
            when(userMapper.toProfileResponse(any(User.class)))
                    .thenAnswer(inv -> profileOf(inv.getArgument(0)));

            AuthResponse response = authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN));

            assertThat(response.refreshToken()).isEqualTo("refresh-fallback");
            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).saveAndFlush(userCaptor.capture());
            assertThat(userCaptor.getValue().getUsername()).startsWith("u_");
            assertThat(userCaptor.getValue().getFirstName()).isEqualTo("User");
            assertThat(userCaptor.getValue().getLastName()).isEqualTo("Google");
        }

        @Test
        @DisplayName("409 – DataIntegrityViolationException on last username attempt throws UsernameAlreadyTakenException")
        void usernameRaceOnLastAttempt() {
            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.empty());
            when(userEmailService.findVerifiedOwner(EMAIL)).thenReturn(Optional.empty());
            when(userEmailService.existsByEmail(EMAIL)).thenReturn(false);
            when(userRepository.existsByUsernameIgnoreCase(anyString())).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_users_username"));

            assertStatus(() -> authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN)),
                    HttpStatus.CONFLICT);

            verifyNoInteractions(userSessionService, userJwtService);
        }

        @Test
        @DisplayName("403 – suspended account cannot sign in with Google")
        void suspendedAccountRejected() {
            User suspended = userWithStatus(UserStatus.SUSPENDED);
            UserIdentity identity = UserIdentity.builder()
                    .id(UUID.randomUUID())
                    .user(suspended)
                    .provider("google")
                    .providerSubject(GOOGLE_SUB)
                    .build();

            when(googleIdTokenVerifier.verify(RAW_ID_TOKEN)).thenReturn(claims());
            when(userIdentityRepository.findByProviderAndProviderSubject("google", GOOGLE_SUB))
                    .thenReturn(Optional.of(identity));

            assertStatus(() -> authService.loginWithGoogle(new GoogleLoginRequest(RAW_ID_TOKEN)),
                    HttpStatus.FORBIDDEN);

            verifyNoInteractions(userSessionService, userJwtService);
        }
    }
}