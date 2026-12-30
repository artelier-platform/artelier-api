package com.artelier.api.config;

import com.artelier.api.auth.service.SessionCacheService;
import com.artelier.api.shared.config.RoleHierarchyConfig;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.artelier.api.auth.security.CustomAccessDeniedHandler;
import com.artelier.api.auth.security.CustomAuthenticationEntryPoint;
import com.artelier.api.auth.security.JwtFilter;
import com.artelier.api.shared.config.SecurityConfig;
import org.springframework.context.annotation.Import;

import java.lang.annotation.*;

/** Real security chain for @WebMvcTest slices. Tests still mock UserJwtService and UserRepository. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({
        SecurityConfig.class,
        RoleHierarchyConfig.class,
        JacksonTestConfig.class,
        SecurityMocksTestConfig.class,
        JwtFilter.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class
})
public @interface WithSecurity {}