package com.artelier.api.messaging.kafka.email.producer;

import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailVerificationProducerTest {

    private static final String TOPIC = "email-verification";

    @Mock
    private KafkaTemplate<String, EmailVerificationRequested> kafkaTemplate;

    private EmailVerificationProducer producer;
    private EmailVerificationRequested event;

    @BeforeEach
    void setUp() {
        producer = new EmailVerificationProducer(kafkaTemplate);
        event = new EmailVerificationRequested(UUID.randomUUID(), "user@example.com", "token");
    }

    @AfterEach
    void clearTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void givenSend(CompletableFuture<SendResult<String, EmailVerificationRequested>> future) {
        when(kafkaTemplate.send(TOPIC, event.email(), event)).thenReturn(future);
    }

    private static CompletableFuture<SendResult<String, EmailVerificationRequested>> success() {
        RecordMetadata metadata = new RecordMetadata(new TopicPartition(TOPIC, 0), 0L, 0, 0L, 0, 0);
        return CompletableFuture.completedFuture(new SendResult<>(null, metadata));
    }

    @Test
    void sendsImmediatelyWithoutTransaction() {
        givenSend(success());

        producer.publish(event);

        verify(kafkaTemplate).send(TOPIC, event.email(), event);
    }

    @Test
    void sendsOnlyAfterCommit() {
        givenSend(success());
        TransactionSynchronizationManager.initSynchronization();

        producer.publish(event);
        verifyNoInteractions(kafkaTemplate);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        verify(kafkaTemplate).send(TOPIC, event.email(), event);
    }

    @Test
    void doesNotSendOnRollback() {
        TransactionSynchronizationManager.initSynchronization();

        producer.publish(event);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void swallowsAsynchronousFailure() {
        givenSend(CompletableFuture.failedFuture(new IllegalStateException("broker rejected")));

        assertThatCode(() -> producer.publish(event)).doesNotThrowAnyException();
    }

    @Test
    void swallowsSynchronousFailure() {
        when(kafkaTemplate.send(TOPIC, event.email(), event))
                .thenThrow(new IllegalStateException("metadata timeout"));

        assertThatCode(() -> producer.publish(event)).doesNotThrowAnyException();
    }
}
