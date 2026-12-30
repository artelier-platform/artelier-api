package com.artelier.api.shared.config;

import com.artelier.api.auth.security.CustomAccessDeniedHandler;
import com.artelier.api.auth.security.CustomAuthenticationEntryPoint;
import com.artelier.api.auth.security.JwtFilter;
import com.artelier.api.shared.security.SecurityRoutes;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;

/**
 * Spring Security configuration class defining the security filter chain,
 * authorization rules, exception handling, and stateless session policies.
 *
 * <p>The application is a stateless REST API authenticated by JWT: no HTTP
 * session is created, no cookies are used for authentication, and every
 * protected request must carry a valid {@code Authorization: Bearer <token>}
 * header. Consequently:</p>
 * <ul>
 *   <li>CSRF protection is disabled — there is no session cookie to protect
 *       against, and CSRF tokens would break stateless clients. This is a
 *       deliberate, safe decision for a JWT-only API (see
 *       {@link #configureCsrf(HttpSecurity)}).</li>
 *   <li>CORS is delegated to the {@link CorsConfigurationSource} bean defined in
 *       {@link CorsConfig}, via {@code cors(Customizer.withDefaults())}.</li>
 *   <li>Session creation is explicitly {@link SessionCreationPolicy#STATELESS},
 *       so no {@code HttpSession} is created or read by the security chain.</li>
 *   <li>JWT validation is performed by {@link JwtFilter}, inserted before the
 *       standard username/password filter so it runs early in the chain.</li>
 * </ul>
 *
 * <h2>Authorization rules</h2>
 * <p>Rules are evaluated <strong>in declaration order</strong>; the first match
 * wins. The current order is:</p>
 * <ol>
 *   <li>{@code OPTIONS /**} — {@code permitAll} as a defensive measure for CORS
 *       preflight, in case the {@code CorsFilter} is ever reordered.</li>
 *   <li>{@link SecurityRoutes#PUBLIC_ROUTES} — matched regardless of HTTP
 *       method (e.g. {@code /api/v1/auth/**}).</li>
 *   <li>{@link SecurityRoutes#PUBLIC_GET_ROUTES} — matched only for {@code GET}
 *       (e.g. public catalog reads).</li>
 *   <li>{@link SecurityRoutes#ADMIN_ROUTES} — requires the {@code ADMIN} role
 *       (expanded via {@link RoleHierarchyConfig}).</li>
 *   <li>anything else — requires authentication.</li>
 * </ol>
 * <p>Any new rule must be inserted with this ordering in mind: a broad
 * {@code permitAll()} placed before a narrower rule would silently override
 * it.</p>
 *
 * <h2>Exception handling</h2>
 * <p>Authentication and authorization failures are rendered by dedicated
 * handlers so that errors follow the same {@code AppResponse} envelope as the
 * rest of the API:</p>
 * <ul>
 *   <li>{@link CustomAuthenticationEntryPoint} — {@code 401 Unauthorized} when
 *       no valid credentials are present.</li>
 *   <li>{@link CustomAccessDeniedHandler} — {@code 403 Forbidden} when
 *       credentials are valid but the caller lacks the required role.</li>
 * </ul>
 *
 * <h2>Method-level security</h2>
 * <p>{@link EnableMethodSecurity} turns on {@code @PreAuthorize},
 * {@code @PostAuthorize}, {@code @PreFilter} and {@code @PostFilter} on beans.
 * Controllers use it for endpoint-specific rules (e.g.
 * {@code @PreAuthorize("hasRole('ADMIN')")} on admin controllers). Without this
 * annotation, those method-level annotations are silently ignored.</p>
 *
 * @see JwtFilter
 * @see SecurityRoutes
 * @see CorsConfig
 * @see RoleHierarchyConfig
 * @see CustomAuthenticationEntryPoint
 * @see CustomAccessDeniedHandler
 */
@RequiredArgsConstructor
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /**
     * Filter that validates the Bearer JWT on each request and populates the
     * {@link org.springframework.security.core.context.SecurityContext} when the
     * token is valid. Invalid or missing tokens are left to the entry point.
     */
    private final JwtFilter jwtFilter;

    /**
     * Renders {@code 401 Unauthorized} responses using the API's standard
     * {@code AppResponse} envelope.
     */
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;

    /**
     * Renders {@code 403 Forbidden} responses using the API's standard
     * {@code AppResponse} envelope.
     */
    private final CustomAccessDeniedHandler accessDeniedHandler;

    /**
     * Authorization manager enforcing {@code ROLE_ADMIN} while respecting the
     * configured role hierarchy (such as {@code ROLE_OWNER > ROLE_ADMIN}).
     */
    private final AuthorizationManager<RequestAuthorizationContext> adminAuthorizationManager;

    /**
     * Configures the security filter chain for HTTP security requests.
     *
     * <p>The chain is assembled from four orthogonal pieces, each configured by
     * a dedicated helper so the intent of every block is visible at a glance:</p>
     * <ol>
     *   <li>{@link #configureCors(HttpSecurity)} — CORS delegation.</li>
     *   <li>{@link #configureCsrf(HttpSecurity)} — CSRF disabled (stateless).</li>
     *   <li>{@link #configureAuthorization(HttpSecurity)} — route rules, in
     *       order.</li>
     *   <li>{@link #configureSessionManagement(HttpSecurity)} — explicit
     *       {@code STATELESS}.</li>
     * </ol>
     * <p>Plus the JWT filter insertion and the exception handling wiring.</p>
     *
     * @param http the {@link HttpSecurity} builder to configure
     * @return the built {@link SecurityFilterChain}; never {@code null}
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        configureCors(http);
        configureCsrf(http);
        configureAuthorization(http);
        configureSessionManagement(http);

        http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        http.exceptionHandling(ex -> ex
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler)
        );

        return http.build();
    }

    /**
     * Delegates CORS handling to the shared
     * {@link CorsConfigurationSource} bean defined in {@link CorsConfig}.
     *
     * @param http the {@link HttpSecurity} builder to configure
     */
    private void configureCors(HttpSecurity http) {
        http.cors(Customizer.withDefaults());
    }

    /**
     * Disables CSRF protection.
     *
     * <p>The API is fully stateless and does not use session cookies for
     * authentication, so CSRF tokens would be pure overhead and would break
     * non-browser clients. This is the recommended configuration for a JWT-only
     * REST API: CSRF attacks rely on the browser automatically attaching
     * credentials (cookies) to cross-origin requests, which does not happen with
     * an {@code Authorization} header set explicitly by the client.</p>
     *
     * <p>{@code // NOSONAR} suppresses the SonarQube rule S4502, which flags
     * every {@code csrf().disable()} without knowing whether the application is
     * stateless. The suppression is scoped to this method and justified by the
     * paragraph above.</p>
     *
     * @param http the {@link HttpSecurity} builder to configure
     */
    private void configureCsrf(HttpSecurity http) {
        http.csrf(AbstractHttpConfigurer::disable); // NOSONAR: stateless JWT API, no session cookies
    }

    /**
     * Configures URL-based authorization rules in the order they must be
     * evaluated.
     *
     * <p>Order matters: {@code requestMatchers} rules are first-match-wins, so
     * broader rules must come after narrower ones. The {@code OPTIONS} catch-all
     * is placed first as a defensive measure for CORS preflight; the remaining
     * rules follow the order documented on the class.</p>
     *
     * @param http the {@link HttpSecurity} builder to configure
     */
    private void configureAuthorization(HttpSecurity http) {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(SecurityRoutes.PUBLIC_ROUTES.toArray(String[]::new)).permitAll()
                .requestMatchers(HttpMethod.GET, SecurityRoutes.PUBLIC_GET_ROUTES.toArray(String[]::new)).permitAll()
                .requestMatchers(SecurityRoutes.ADMIN_ROUTES.toArray(String[]::new))
                .access(adminAuthorizationManager)
                .anyRequest().authenticated()
        );
    }

    /**
     * Forces {@link SessionCreationPolicy#STATELESS} so that no
     * {@code HttpSession} is created or read by the security chain.
     *
     * <p>Without this, the default {@code SecurityContextPersistenceFilter} can
     * create empty sessions under some conditions and reintroduces state that
     * the JWT model does not need. Making it explicit also prevents future
     * changes (e.g. adding form login) from silently reintroducing sessions.</p>
     *
     * @param http the {@link HttpSecurity} builder to configure
     */
    private void configureSessionManagement(HttpSecurity http) {
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }
}