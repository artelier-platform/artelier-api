package com.artelier.api.config;

import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.user.repository.UserRepository;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration
public class SecurityMocksTestConfig {

    @Bean
    UserJwtService userJwtService() {
        return Mockito.mock(UserJwtService.class);
    }

    @Bean
    UserRepository userRepository() {
        return Mockito.mock(UserRepository.class);
    }

    @Bean
    UserSessionService userSessionService() {
        return Mockito.mock(UserSessionService.class);
    }
}