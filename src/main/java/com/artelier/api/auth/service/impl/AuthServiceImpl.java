package com.artelier.api.auth.service.impl;

import com.artelier.api.auth.dto.request.LoginRequest;
import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.exception.UsernameAlreadyTakenException;
import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.auth.service.UserSessionService;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.mapper.UserMapper;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.UserEmailService;
import lombok.AllArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@AllArgsConstructor
@Service
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final UserEmailService userEmailService;
    private final UserSessionService userSessionService;
    private final UserJwtService UserJwtService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptServiceImpl loginAttemptService;
    private final UserMapper userMapper;


    @Override
    public AuthResponse login(LoginRequest loginRequest) {
        throw new UnsupportedOperationException("TODO");
    }

    @Override
    @Transactional
    public UserProfileResponse register(RegisterRequest registerRequest) {

        userRepository.findByUsernameIgnoreCase(registerRequest.username())
                .ifPresent(existingUser -> {
                    throw new UsernameAlreadyTakenException(registerRequest.username());
                });


        User user = User.builder()
                .username(registerRequest.username())
                .passwordHash(passwordEncoder.encode(registerRequest.password()))
                .firstName(registerRequest.firstName())
                .lastName(registerRequest.lastName())
                .phoneCountryCode(registerRequest.phoneCountryCode())
                .phoneNumber(registerRequest.phoneNumber())
                .role(Role.BUYER)
                .status(UserStatus.PENDING_VERIFICATION)
                .build();

        userRepository.save(user);

        userEmailService.addEmail(
                user.getId(),
                registerRequest.email()
        );

        return userMapper.toProfileResponse(user);
    }

    @Override
    public AuthResponse refresh(String refreshToken) {
        throw new UnsupportedOperationException("TODO");
    }

    @Override
    public void logout(String refreshToken) {
        throw new UnsupportedOperationException("TODO");
    }
}