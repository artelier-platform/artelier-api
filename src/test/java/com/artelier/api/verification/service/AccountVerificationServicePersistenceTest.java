package com.artelier.api.verification.service;

import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.verification.service.impl.AccountVerificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Complements {@link AccountVerificationServiceTest}: focuses on persistence
 * side effects (when {@code save} is, and is not, called) and on email-list
 * edge cases.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AccountVerificationService - persistence and edge cases")
class AccountVerificationServicePersistenceTest {

    @Mock private UserRepository userRepository;
    @Mock private UserEmailRepository emailRepository;

    @InjectMocks private AccountVerificationServiceImpl service;

    private UUID userId;
    private User user;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        user = User.builder().id(userId).username("Geronimo01").role(Role.BUYER)
                .status(UserStatus.PENDING_VERIFICATION).build();
        lenient().when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    private UserEmail email(boolean verified) {
        return UserEmail.builder()
                .id(UUID.randomUUID())
                .email(UUID.randomUUID() + "@example.com")
                .user(user)
                .isVerified(verified)
                .verifiedAt(verified ? Instant.now() : null)
                .build();
    }

    private void givenEmails(UserEmail... emails) {
        lenient().when(emailRepository.findByUserId(userId)).thenReturn(List.of(emails));
    }

    // =========================================================
    // Activation persists
    // =========================================================

    @Test
    @DisplayName("activation saves the user exactly once, already in ACTIVE state")
    void activationIsPersisted() {
        givenEmails(email(true));

        UserStatus result = service.activateIfEligible(userId);

        assertThat(result).isEqualTo(UserStatus.ACTIVE);
        verify(userRepository, times(1)).save(user);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("several verified emails still activate once (anyMatch, not per-email)")
    void severalVerifiedEmailsSaveOnce() {
        givenEmails(email(true), email(true), email(false));

        service.activateIfEligible(userId);

        verify(userRepository, times(1)).save(user);
    }

    @Test
    @DisplayName("a verified email among unverified ones is enough, whatever its position")
    void verifiedEmailInAnyPosition() {
        givenEmails(email(false), email(false), email(true));

        assertThat(service.activateIfEligible(userId)).isEqualTo(UserStatus.ACTIVE);
    }

    // =========================================================
    // No activation => no write
    // =========================================================

    @Test
    @DisplayName("pending user with only unverified emails: stays PENDING and nothing is saved")
    void onlyUnverifiedEmails() {
        givenEmails(email(false), email(false));

        UserStatus result = service.activateIfEligible(userId);

        assertThat(result).isEqualTo(UserStatus.PENDING_VERIFICATION);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("pending user with no emails at all: stays PENDING and nothing is saved")
    void noEmails() {
        givenEmails();

        UserStatus result = service.activateIfEligible(userId);

        assertThat(result).isEqualTo(UserStatus.PENDING_VERIFICATION);
        verify(userRepository, never()).save(any());
    }

    @ParameterizedTest(name = "{0} with a verified email is left untouched")
    @EnumSource(value = UserStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING_VERIFICATION")
    @DisplayName("non-pending users are never modified nor saved (idempotent)")
    void nonPendingIsUntouched(UserStatus status) {
        user.setStatus(status);
        givenEmails(email(true));

        UserStatus result = service.activateIfEligible(userId);

        assertThat(result).isEqualTo(status);
        assertThat(user.getStatus()).isEqualTo(status);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("calling it twice is idempotent: the second call does not save again")
    void secondCallDoesNotSaveAgain() {
        givenEmails(email(true));

        UserStatus first = service.activateIfEligible(userId);
        UserStatus second = service.activateIfEligible(userId);

        assertThat(first).isEqualTo(UserStatus.ACTIVE);
        assertThat(second).isEqualTo(UserStatus.ACTIVE);
        verify(userRepository, times(1)).save(user);
    }

    // =========================================================
    // Unknown user
    // =========================================================

    @Test
    @DisplayName("404 – unknown user: UserNotFoundException, emails are never queried and nothing is saved")
    void unknownUserShortCircuits() {
        UUID other = UUID.randomUUID();
        when(userRepository.findById(other)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.activateIfEligible(other))
                .isInstanceOfSatisfying(UserNotFoundException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));

        verifyNoInteractions(emailRepository);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("the emails are looked up by the same id that was requested")
    void emailsLookedUpByUserId() {
        givenEmails(email(false));

        service.activateIfEligible(userId);

        verify(emailRepository).findByUserId(userId);
    }
}