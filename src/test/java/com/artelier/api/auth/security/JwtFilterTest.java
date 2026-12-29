package com.artelier.api.auth.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.shared.security.SecurityRoutes;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("JwtFilter")
class JwtFilterTest {

    @Mock private UserJwtService userJwtService;
    @Mock private UserRepository userRepository;
    @Mock private CustomAuthenticationEntryPoint authenticationEntryPoint;
    @Mock private AccessDeniedHandler accessDeniedHandler;
    @Mock private UserSessionService userSessionService;
    @Mock private SessionCacheService sessionCacheService;
    @Mock private HttpServletResponse response;
    @Mock private FilterChain filterChain;

    private JwtFilter filter;

    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        filter = new JwtFilter(userJwtService, userRepository,
                authenticationEntryPoint, accessDeniedHandler,
                userSessionService, sessionCacheService);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private User userWith(UserStatus status) {
        return User.builder()
                .id(userId)
                .username("Geronimo01")
                .passwordHash("hash")
                .firstName("Geronimo").lastName("Rodriguez")
                .phoneCountryCode("+57").phoneNumber("3001234567")
                .role(Role.BUYER)
                .status(status)
                .build();
    }

    /** A REAL request (not a mock): headers are set with addHeader, never with when(). */
    private MockHttpServletRequest request(String servletPath) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setServletPath(servletPath);
        return req;
    }

    private MockHttpServletRequest requestWithBearer(String servletPath, String token) {
        MockHttpServletRequest req = request(servletPath);
        req.addHeader("Authorization", "Bearer " + token);
        return req;
    }

    /** Valid access token whose user id and session id are extracted; the session state is parametrized. */
    private void givenValidToken(boolean sessionActive) {
        when(userJwtService.validateToken("good", TokenReason.ACCESS)).thenReturn(true);
        when(userJwtService.extractUserId("good")).thenReturn(userId);
        when(userJwtService.extractSessionId("good")).thenReturn(sessionId);
        when(userSessionService.isActive(sessionId, userId)).thenReturn(sessionActive);
    }

    /** Valid access token whose session is already cached: Postgres is never asked about it. */
    private void givenCachedSession() {
        when(userJwtService.validateToken("good", TokenReason.ACCESS)).thenReturn(true);
        when(userJwtService.extractUserId("good")).thenReturn(userId);
        when(userJwtService.extractSessionId("good")).thenReturn(sessionId);
        when(sessionCacheService.isValid(sessionId, userId)).thenReturn(true);
    }

    // =========================================================
    // shouldNotFilter
    // =========================================================

    @Test
    @DisplayName("public /auth/ endpoints are never filtered, so a stale Bearer cannot break them")
    void publicAuthEndpointsSkipped() {
        for (String path : SecurityRoutes.PUBLIC_AUTH_ROUTES) {
            MockHttpServletRequest req = request(path);
            assertThat(filter.shouldNotFilter(req)).isTrue();
        }
    }

    // =========================================================
    // without usable credentials
    // =========================================================

    @Nested
    @DisplayName("without usable credentials: continues unauthenticated")
    class WithoutCredentials {

        @Test
        @DisplayName("no Authorization header")
        void noHeader() throws Exception {
            MockHttpServletRequest req = request("/user/profile");

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }

        @Test
        @DisplayName("a scheme that is not Bearer")
        void nonBearerScheme() throws Exception {
            MockHttpServletRequest req = request("/user/profile");
            req.addHeader("Authorization", "Basic abc");

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
        }

        @Test
        @DisplayName("token that does not validate (bad signature, expired, malformed)")
        void invalidToken() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "bad");
            when(userJwtService.validateToken("bad", TokenReason.ACCESS)).thenReturn(false);

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }

        @Test
        @DisplayName("valid signature but sub is not a UUID: never a 500")
        void badSubject() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            when(userJwtService.validateToken("good", TokenReason.ACCESS)).thenReturn(true);
            when(userJwtService.extractUserId("good"))
                    .thenThrow(new JwtException("bad sub"));

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
            verify(authenticationEntryPoint, never()).commence(any(), any(), any());
        }

        @Test
        @DisplayName("valid signature but no usable sid claim")
        void badSession() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            when(userJwtService.validateToken("good", TokenReason.ACCESS)).thenReturn(true);
            when(userJwtService.extractUserId("good")).thenReturn(userId);
            when(userJwtService.extractSessionId("good"))
                    .thenThrow(new JwtException("bad sid"));

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
        }
    }

    // =========================================================
    // valid token, rejected by DB state
    // =========================================================

    @Nested
    @DisplayName("valid token, rejected by the database state")
    class RejectedByDatabase {

        @Test
        @DisplayName("401 – the user no longer exists")
        void userMissing() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(true);
            when(userRepository.findById(userId)).thenReturn(Optional.empty());

            filter.doFilterInternal(req, response, filterChain);

            verify(authenticationEntryPoint).commence(
                    eq(req), eq(response), any(BadCredentialsException.class));
            verify(filterChain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("401 – the account is suspended, even with a live session")
        void suspended() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(true);
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.SUSPENDED)));

            filter.doFilterInternal(req, response, filterChain);

            verify(authenticationEntryPoint).commence(
                    eq(req), eq(response), any(BadCredentialsException.class));
        }

        @Test
        @DisplayName("revoked or expired session: continues unauthenticated")
        void staleSession() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(false);

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
            verify(userRepository, never()).findById(any());
        }

        @Test
        @DisplayName("the session is checked against the user in the token (sid of another user is not enough)")
        void sessionCheckedAgainstUser() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(false);

            filter.doFilterInternal(req, response, filterChain);

            verify(userSessionService).isActive(sessionId, userId);
        }
    }

    // =========================================================
    // valid token, active user and active session
    // =========================================================

    @Nested
    @DisplayName("valid token, active user and active session")
    class ActiveUser {

        @Test
        @DisplayName("authenticates with a UserPrincipal and continues the chain")
        void authenticates() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(true);
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.ACTIVE)));

            filter.doFilterInternal(req, response, filterChain);

            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
            assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                    .isInstanceOf(UserPrincipal.class);
            verify(filterChain).doFilter(req, response);
        }

        @Test
        @DisplayName("the authorities come from the database, never from the token's role claim")
        void authoritiesFromDb() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(true);
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.ACTIVE)));

            filter.doFilterInternal(req, response, filterChain);

            verify(userJwtService, never()).extractRole(anyString());
            assertThat(Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication()).getAuthorities())
                    .extracting(Object::toString)
                    .containsExactly("ROLE_BUYER");
        }

        @Test
        @DisplayName("PENDING_VERIFICATION can authenticate on the routes allowed for unverified accounts")
        void pendingVerificationAllowedOnEmailRoutes() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/emails/add", "good");
            givenValidToken(true);
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.PENDING_VERIFICATION)));

            filter.doFilterInternal(req, response, filterChain);

            verify(filterChain).doFilter(req, response);
        }

        @Test
        @DisplayName("an already authenticated context is left untouched: no database lookups")
        void alreadyAuthenticated() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            var existing = new UsernamePasswordAuthenticationToken("existing", null, List.of());
            SecurityContextHolder.getContext().setAuthentication(existing);
            when(userJwtService.validateToken("good", TokenReason.ACCESS)).thenReturn(true);

            filter.doFilterInternal(req, response, filterChain);

            assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(existing);
            verify(userRepository, never()).findById(any());
            verify(filterChain).doFilter(req, response);
        }
    }

    // =========================================================
    // session cache (cache-aside)
    // =========================================================

    @Nested
    @DisplayName("session cache")
    class SessionCaching {

        @Test
        @DisplayName("cache hit: authenticates without checking the session in Postgres")
        void cacheHit() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenCachedSession();
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.ACTIVE)));

            filter.doFilterInternal(req, response, filterChain);

            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
            verifyNoInteractions(userSessionService);
            verify(sessionCacheService, never()).put(any(), any());
        }

        @Test
        @DisplayName("cache miss with an active session: caches it")
        void cacheMissActive() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(true);
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.ACTIVE)));

            filter.doFilterInternal(req, response, filterChain);

            verify(userSessionService).isActive(sessionId, userId);
            verify(sessionCacheService).put(sessionId, userId);
        }

        @Test
        @DisplayName("cache miss with a revoked session: nothing is cached")
        void cacheMissInactive() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenValidToken(false);

            filter.doFilterInternal(req, response, filterChain);

            verify(sessionCacheService, never()).put(any(), any());
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }

        @Test
        @DisplayName("401 - suspended account, even on a cache hit")
        void cacheHitSuspendedUser() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenCachedSession();
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.SUSPENDED)));

            filter.doFilterInternal(req, response, filterChain);

            verify(authenticationEntryPoint).commence(
                    eq(req), eq(response), any(BadCredentialsException.class));
            verify(filterChain, never()).doFilter(any(), any());
        }
    }

    @Nested
    @DisplayName("PENDING_VERIFICATION on routes that are not allowed")
    class PendingUserRestrictions {

        private void givenPendingUser() {
            givenValidToken(true);
            when(userRepository.findById(userId))
                    .thenReturn(Optional.of(userWith(UserStatus.PENDING_VERIFICATION)));
        }

        @Test
        @DisplayName("403 on a protected route")
        void forbidden() throws Exception {
            MockHttpServletRequest req = requestWithBearer("/user/profile", "good");
            givenPendingUser();

            filter.doFilterInternal(req, response, filterChain);

            verify(accessDeniedHandler).handle(
                    eq(req), eq(response), any(AccessDeniedException.class));
            verify(filterChain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("public GET routes continue as anonymous")
        void publicGetRoutesAreAnonymous() throws Exception {
            for (String route : SecurityRoutes.PUBLIC_GET_ROUTES) {
                String path = route.replace("**", "1").replace("*", "1");
                MockHttpServletRequest req = requestWithBearer(path, "good");
                req.setMethod("GET");
                givenPendingUser();

                filter.doFilterInternal(req, response, filterChain);

                verify(filterChain).doFilter(req, response);
                assertThat(SecurityContextHolder.getContext().getAuthentication())
                        .as("route %s should be anonymous", route)
                        .isNull();

                SecurityContextHolder.clearContext();
                clearInvocations(filterChain); // if using Mockito
            }
        }
    }
}