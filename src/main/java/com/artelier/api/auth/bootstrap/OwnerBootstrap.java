package com.artelier.api.auth.bootstrap;

import com.artelier.api.auth.dto.request.ForgotPasswordRequest;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.util.StringNormalizer;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerBootstrap implements ApplicationRunner {

    private static final String USERNAME = "OWNER";

    private final UserRepository userRepository;
    private final UserEmailRepository userEmailRepository;
    private final AppProperties appProperties;
    private final AuthService authService;

    @Override
    public void run(ApplicationArguments args) {
        if (ownerExists()) {
            log.info("OWNER account already exists. Bootstrap skipped.");
            return;
        }

        String email = StringNormalizer.normalizeLowerTrim(appProperties.getOwnerEmail());

        var existingEmail = userEmailRepository.findByEmail(email);
        if (existingEmail.isPresent()) {
            rejectIfTakenByAnotherUser(existingEmail.get());
            log.warn("Configured OWNER email is already registered. Bootstrap skipped.");
            return;
        }

        if (saveOwner(email)) {
            sendPasswordReset(email);
        }
    }

    private boolean ownerExists() {
        return userRepository.findByRole(Role.OWNER).isPresent();
    }

    private void rejectIfTakenByAnotherUser(UserEmail email) {
        boolean ownedByOwner = email.getUser() != null && email.getUser().getRole() == Role.OWNER;
        if (email.isVerified() && !ownedByOwner) {
            throw ArtelierException.conflict("The configured OWNER email is already registered.");
        }
    }

    /** Returns false if another instance created the OWNER first. Retries once if the username is taken. */
    private boolean saveOwner(String email) {
        String username = USERNAME;
        for (int attempt = 1; ; attempt++) {
            try {
                userRepository.saveAndFlush(buildOwner(email, username));
                log.info("OWNER account created with username {}.", username);
                return true;
            } catch (DataIntegrityViolationException ex) {
                if (ownerExists()) {
                    log.info("OWNER account was created by another application instance. Bootstrap skipped.");
                    return false;
                }
                if (attempt > 1 || !isUsernameConstraint(ex)) {
                    throw ex;
                }
                log.warn("OWNER username is taken. Retrying with a unique username.");
                username = USERNAME + "_" + UUID.randomUUID().toString().substring(0, 8);
            }
        }
    }

    private boolean isUsernameConstraint(DataIntegrityViolationException ex) {
        // Also matches uk_users_username_lower
        String message = ex.getMessage();
        return message != null && message.contains("uk_users_username");
    }

    private User buildOwner(String email, String username) {
        User owner = User.builder()
                .username(username)
                .firstName("OWNER")
                .lastName("API")
                .status(UserStatus.ACTIVE)
                .role(Role.OWNER)
                .emails(new ArrayList<>())
                .build();
        owner.getEmails().add(UserEmail.builder()
                .user(owner)
                .email(email)
                .primary(true)
                .verified(true)
                .verifiedAt(Instant.now())
                .build());
        return owner;
    }

    private void sendPasswordReset(String email) {
        try {
            authService.forgotPassword(new ForgotPasswordRequest(email));
        } catch (RuntimeException ex) {
            log.warn("Failed to dispatch OWNER password-reset email. Bootstrap continues.", ex);
        }
    }
}