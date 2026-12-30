package com.artelier.api.auth.bootstrap;

import com.artelier.api.auth.dto.request.ForgotPasswordRequest;
import com.artelier.api.auth.service.AuthService;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OwnerBootstrapTest {

    private static final String EMAIL = "owner@example.com";

    @Mock private UserRepository userRepository;
    @Mock private UserEmailRepository userEmailRepository;
    @Mock private AuthService authService;

    private OwnerBootstrap bootstrap;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.setOwnerEmail("  Owner@Example.COM  ");
        bootstrap = new OwnerBootstrap(userRepository, userEmailRepository, properties, authService);
    }

    private void run() {
        bootstrap.run(new DefaultApplicationArguments());
    }

    @Test
    void skipsWhenOwnerExists() {
        when(userRepository.findByRole(Role.OWNER)).thenReturn(Optional.of(new User()));

        run();

        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(userEmailRepository, authService);
    }

    @Test
    void createsActiveOwnerWithNormalizedVerifiedPrimaryEmail() {
        when(userRepository.findByRole(Role.OWNER)).thenReturn(Optional.empty());

        run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User owner = captor.getValue();

        assertThat(owner.getRole()).isEqualTo(Role.OWNER);
        assertThat(owner.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(owner.getPasswordHash()).isNull();
        assertThat(owner.getEmails()).singleElement().satisfies(email -> {
            assertThat(email.getEmail()).isEqualTo(EMAIL);
            assertThat(email.isPrimary()).isTrue();
            assertThat(email.isVerified()).isTrue();
            assertThat(email.getVerifiedAt()).isNotNull();
            assertThat(email.getUser()).isSameAs(owner);
        });
        verify(authService).forgotPassword(new ForgotPasswordRequest(EMAIL));
    }

    @Test
    void rejectsEmailOwnedBySomeoneElse() {
        when(userRepository.findByRole(Role.OWNER)).thenReturn(Optional.empty());
        when(userEmailRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(UserEmail.builder().email(EMAIL).verified(true).build()));

        assertThatThrownBy(this::run).isInstanceOf(ArtelierException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }

    /** BUG: another instance commits between the role check and the email check. */
    @Test
    void toleratesOwnerCreatedBetweenRoleAndEmailChecks() {
        when(userRepository.findByRole(Role.OWNER))
                .thenReturn(Optional.empty(), Optional.of(new User()));
        when(userEmailRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(UserEmail.builder().email(EMAIL).verified(false).build()));

        assertThatCode(this::run).doesNotThrowAnyException();
    }

    @Test
    void toleratesLosingTheInsertRace() {
        when(userRepository.findByRole(Role.OWNER))
                .thenReturn(Optional.empty(), Optional.of(new User()));
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("uk_users_single_owner"));

        assertThatCode(this::run).doesNotThrowAnyException();

        verifyNoInteractions(authService);
    }

    @Test
    void propagatesUnrelatedIntegrityViolations() {
        when(userRepository.findByRole(Role.OWNER)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("other constraint"));

        assertThatThrownBy(this::run).isInstanceOf(DataIntegrityViolationException.class);

        verifyNoInteractions(authService);
    }

    /** BUG: a mail provider outage aborts application startup. */
    @Test
    void mailFailureDoesNotAbortStartup() {
        when(userRepository.findByRole(Role.OWNER)).thenReturn(Optional.empty());
        doThrow(new RuntimeException("Brevo down"))
                .when(authService).forgotPassword(any());

        assertThatCode(this::run).doesNotThrowAnyException();
    }
}
