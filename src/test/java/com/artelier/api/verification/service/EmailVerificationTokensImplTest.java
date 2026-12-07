package com.artelier.api.verification.service;

import com.artelier.api.auth.enums.TokenReason;
import com.artelier.api.auth.security.UserJwtService;
import com.artelier.api.verification.exception.InvalidEmailVerificationTokenException;
import com.artelier.api.verification.exception.InvalidEmailVerificationTokenException.Reason;
import com.artelier.api.verification.service.impl.EmailVerificationTokensImpl;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailVerificationTokensImplTest {

    @Mock
    private UserJwtService userJwtService;

    @InjectMocks
    private EmailVerificationTokensImpl tokens;

    private final UUID emailId = UUID.randomUUID();

    @Test
    void issuesToken() {
        when(userJwtService.generateEmailVerificationToken(emailId, "a@b.co")).thenReturn("jwt");

        assertThat(tokens.issue(emailId, "a@b.co")).isEqualTo("jwt");
    }

    @Test
    void issueRejectsNullArguments() {
        assertThatThrownBy(() -> tokens.issue(null, "a@b.co")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> tokens.issue(emailId, null)).isInstanceOf(NullPointerException.class);
        verifyNoInteractions(userJwtService);
    }

    @Test
    void issueRejectsBlankEmail() {
        assertThatThrownBy(() -> tokens.issue(emailId, "  ")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(userJwtService);
    }

    @Test
    void parsesValidToken() {
        when(userJwtService.extractUserId("jwt")).thenReturn(emailId);

        assertThat(tokens.parse("jwt")).isEqualTo(emailId);
        verify(userJwtService).validateReason("jwt", TokenReason.EMAIL_VERIFICATION);
    }

    @Test
    void mapsJwtFailureToInvalidOrExpired() {
        assertInvalidOrExpired(new JwtException("expired"));
    }

    @Test
    void mapsIllegalArgumentToInvalidOrExpired() {
        assertInvalidOrExpired(new IllegalArgumentException("blank token"));
    }

    private void assertInvalidOrExpired(RuntimeException cause) {
        doThrow(cause).when(userJwtService).validateReason("jwt", TokenReason.EMAIL_VERIFICATION);

        assertThatThrownBy(() -> tokens.parse("jwt"))
                .isInstanceOfSatisfying(InvalidEmailVerificationTokenException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.INVALID_OR_EXPIRED))
                .hasCause(cause);
        verify(userJwtService, never()).extractUserId(any());
    }

    @Test
    void mapsBadSubjectToMalformedSubject() {
        JwtException cause = new JwtException("not a uuid");
        when(userJwtService.extractUserId("jwt")).thenThrow(cause);

        assertThatThrownBy(() -> tokens.parse("jwt"))
                .isInstanceOfSatisfying(InvalidEmailVerificationTokenException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.MALFORMED_SUBJECT))
                .hasCause(cause);
    }
}
