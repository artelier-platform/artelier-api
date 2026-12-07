package com.artelier.api.messaging.kafka.email.event;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailVerificationRequestedTest {

    private final UUID userId = UUID.randomUUID();

    @Test
    void keepsValidValues() {
        EmailVerificationRequested event = new EmailVerificationRequested(userId, "a@b.co", "token");

        assertThat(event.userId()).isEqualTo(userId);
        assertThat(event.email()).isEqualTo("a@b.co");
        assertThat(event.token()).isEqualTo("token");
    }

    @Test
    void rejectsNullUserId() {
        assertThatThrownBy(() -> new EmailVerificationRequested(null, "a@b.co", "token"))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsMissingEmail(String email) {
        assertThatThrownBy(() -> new EmailVerificationRequested(userId, email, "token"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("email");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsMissingToken(String token) {
        assertThatThrownBy(() -> new EmailVerificationRequested(userId, "a@b.co", token))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("token");
    }
}
