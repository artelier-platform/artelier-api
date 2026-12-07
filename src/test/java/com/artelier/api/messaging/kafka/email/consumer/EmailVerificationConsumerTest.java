package com.artelier.api.messaging.kafka.email.consumer;

import com.artelier.api.integration.mail.service.VerificationMailSender;
import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmailVerificationConsumerTest {

    @Mock
    private VerificationMailSender verificationMailSender;

    @InjectMocks
    private EmailVerificationConsumer consumer;

    private final EmailVerificationRequested event =
            new EmailVerificationRequested(UUID.randomUUID(), "user@example.com", "token");

    @Test
    void forwardsEmailAndToken() {
        consumer.consume(event);

        verify(verificationMailSender).sendEmailVerification("user@example.com", "token");
    }

    @Test
    void propagatesFailureSoKafkaCanRetry() {
        RuntimeException failure = new IllegalStateException("provider down");
        doThrow(failure).when(verificationMailSender).sendEmailVerification("user@example.com", "token");

        assertThatThrownBy(() -> consumer.consume(event)).isSameAs(failure);
    }
}
