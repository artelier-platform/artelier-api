package com.artelier.api.auth.security;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.shared.security.SecurityRoutes;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

import static com.artelier.api.shared.security.SecurityPathMatcher.matchesAny;

/**
 * Servlet filter that validates Bearer access JWTs, checks session validity
 * using a cache-aside strategy, enforces account status rules, and populates
 * the Spring Security {@link SecurityContextHolder}.
 *
 * <p>Users with {@link UserStatus#PENDING_VERIFICATION} retain a valid session
 * but are restricted to {@link SecurityRoutes#USER_PENDING_VERIFICATION_ROUTES}.
 * Other protected routes return 403, whereas public {@code GET} routes continue
 * anonymously. Invalid or inactive tokens clear the security context and pass
 * the request down the filter chain so downstream security rules handle it.</p>
 */
@AllArgsConstructor
@Component
public class JwtFilter extends OncePerRequestFilter {

    private final UserJwtService userJwtService;
    private final UserRepository userRepository;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final AccessDeniedHandler accessDeniedHandler;
    private final UserSessionService userSessionService;
    private final SessionCacheService sessionCacheService;

    /**
     * Skips token filtering for public authentication endpoints.
     *
     * @param request current HTTP request
     * @return {@code true} if the request path matches
     *         {@link SecurityRoutes#PUBLIC_AUTH_ROUTES}
     */
    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        return matchesAny(SecurityRoutes.PUBLIC_AUTH_ROUTES, request.getServletPath());
    }

    /**
     * Checks whether the requested path is permitted for users whose email is
     * still pending verification.
     *
     * @param request current HTTP request
     * @return {@code true} if the path is allowed for pending-verification users
     */
    protected boolean isAllowedForPendingUser(HttpServletRequest request) {
        return matchesAny(SecurityRoutes.USER_PENDING_VERIFICATION_ROUTES, request.getServletPath());
    }

    /**
     * Determines whether the request is a {@code GET} targeting a route listed
     * in {@link SecurityRoutes#PUBLIC_GET_ROUTES}.
     *
     * @param request current HTTP request
     * @return {@code true} if the request targets a public GET endpoint
     */
    private boolean isPublicGet(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod())
                && matchesAny(SecurityRoutes.PUBLIC_GET_ROUTES, request.getServletPath());
    }

    /**
     * Clears the security context and delegates a 401 unauthorized response to
     * {@link #authenticationEntryPoint}.
     *
     * @param request  current HTTP request
     * @param response current HTTP response
     * @throws IOException if writing the error response fails
     */
    private void rejectUnauthorized(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        SecurityContextHolder.clearContext();
        authenticationEntryPoint.commence(
                request,
                response,
                new BadCredentialsException("Invalid authentication credentials")
        );
    }

    /**
     * Enforces access rules based on the authenticated user's
     * {@link UserStatus}.
     *
     * @param user        loaded user entity
     * @param request     current HTTP request
     * @param response    current HTTP response
     * @param filterChain remaining filter chain
     * @return {@code true} if authentication should be attached to the security
     *         context; {@code false} if the response was already handled or
     *         forwarded anonymously
     * @throws IOException      if writing the response fails
     * @throws ServletException if continuing the filter chain fails
     */
    private boolean handleUserStatus(
            User user,
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws IOException, ServletException {

        UserStatus status = user.getStatus();

        if (status == UserStatus.ACTIVE) {
            return true;
        }

        if (status != UserStatus.PENDING_VERIFICATION) {
            rejectUnauthorized(request, response);
            return false;
        }

        if (isAllowedForPendingUser(request)) {
            return true;
        }

        if (isPublicGet(request)) {
            filterChain.doFilter(request, response);
        } else {
            SecurityContextHolder.clearContext();
            accessDeniedHandler.handle(
                    request,
                    response,
                    new AccessDeniedException("Email verification required")
            );
        }
        return false;
    }

    /**
     * Verifies session ownership and activity using a cache-aside lookup:
     * checks Redis via {@link SessionCacheService}, falls back to PostgreSQL via
     * {@link UserSessionService}, and populates the cache on a valid DB hit.
     *
     * @param sessionId session identifier extracted from the JWT
     * @param userId    user identifier extracted from the JWT
     * @return {@code true} if the session is active for the user
     */
    private boolean isSessionValid(UUID sessionId, UUID userId) {
        if (sessionCacheService.isValid(sessionId, userId)) {
            return true;
        }
        if (!userSessionService.isActive(sessionId, userId)) {
            return false;
        }
        sessionCacheService.put(sessionId, userId);
        return true;
    }

    /**
     * Extracts and validates the Bearer access token, verifies session and
     * account status, and populates {@link SecurityContextHolder} when valid.
     *
     * @param request     current HTTP request
     * @param response    current HTTP response
     * @param filterChain remaining filter chain
     * @throws ServletException if a downstream filter or servlet throws
     * @throws IOException      if an I/O error occurs during filtering
     */
    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        String header = request.getHeader("Authorization");

        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7);

        if (!userJwtService.validateToken(token, TokenReason.ACCESS)) {
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            filterChain.doFilter(request, response);
            return;
        }

        UUID userId;
        UUID sessionId;

        try {
            userId = userJwtService.extractUserId(token);
            sessionId = userJwtService.extractSessionId(token);
        } catch (JwtException | IllegalArgumentException e) {
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        if (!isSessionValid(sessionId, userId)) {
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        User user = userRepository.findById(userId).orElse(null);

        if (user == null) {
            rejectUnauthorized(request, response);
            return;
        }

        if (!handleUserStatus(user, request, response, filterChain)) {
            return;
        }

        UserPrincipal principal = new UserPrincipal(user);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                );
        SecurityContextHolder.getContext().setAuthentication(authentication);

        filterChain.doFilter(request, response);
    }
}