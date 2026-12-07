package com.artelier.api.messaging.kafka.email.producer;

import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Kafka producer responsible for publishing {@link EmailVerificationRequested}
 * events to the {@code email-verification} topic.
 *
 * <p>This component is the entry point of the asynchronous email verification
 * flow: it decouples the business logic that triggers a verification (e.g.,
 * user registration) from the actual delivery of the email, which is handled
 * later by {@code EmailVerificationConsumer}.</p>
 *
 * <p>The event key is set to the recipient's email address so that all events
 * for the same user are routed to the same partition, preserving ordering
 * per recipient.</p>
 *
 * <h2>Transactional behavior</h2>
 * <p>If a Spring-managed transaction is active on the calling thread, the
 * event is not published immediately. Instead, to send is deferred and
 * executed in an {@link TransactionSynchronization#afterCommit() afterCommit}
 * callback, ensuring that no verification email is dispatched for a
 * registration that ultimately rolls back. When no transaction is active,
 * the event is published synchronously right away.</p>
 *
 * <p>Note that the event is published <em>after</em> the transaction commits,
 * not as part of it. Kafka is not enlisted in the database transaction, so
 * there is a small window between commit and publish in which the process
 * could crash and the event would be lost. This is accepted as part of the
 * best-effort contract described below; if stronger guarantees are ever
 * needed, the transactional outbox pattern is the appropriate replacement.</p>
 *
 * <h2>Failure semantics (D14-A)</h2>
 * <p>Publishing is best-effort with respect to the caller: any failure to
 * hand the record off to Kafka (broker down, metadata timeout, serialization
 * error, etc.) is logged and swallowed so that it never aborts or rolls back
 * the surrounding business operation. This is a deliberate trade-off: a
 * missing verification email is recoverable (the user can request it again),
 * whereas failing the registration because Kafka is unavailable is not
 * acceptable.</p>
 *
 * <p>Because failures are swallowed, callers cannot distinguish a successful
 * publishing from a failed one. If a caller ever needs that distinction, it
 * should not rely on this method's return value (which is {@code void}) but
 * instead listen to the outcome through a dedicated metric or event.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class EmailVerificationProducer {

    /**
     * Name of the Kafka topic where verification events are published.
     *
     * <p>Kept in sync with the topic declared in
     * {@code KafkaConfig#emailVerificationTopic()} and the
     * {@code @KafkaListener} annotation on
     * {@code EmailVerificationConsumer}. Any change here must be mirrored in
     * both places.</p>
     */
    private static final String TOPIC = "email-verification";

    private final KafkaTemplate<String, EmailVerificationRequested> kafkaTemplate;

    /**
     * Publishes an {@link EmailVerificationRequested} event to the
     * {@code email-verification} topic.
     *
     * <p>If a transaction is active on the current thread, the publication is
     * deferred until the transaction commits (see
     * {@link TransactionSynchronizationManager#isSynchronizationActive()}). If
     * the transaction rolls back, the event is never sent. Otherwise, the
     * event is published immediately.</p>
     *
     * <p>The email address is used as the message key to guarantee that
     * events for the same recipient land on the same partition and are
     * processed in order.</p>
     *
     * <p>This method never throws: any failure to publish is logged and
     * discarded so that the calling business flow is not affected
     * (see the class-level D14-A note).</p>
     *
     * @param event the verification event to publish; must not be {@code null}
     *              and its {@code email} field must not be {@code null} or
     *              blank, since it is used as the partition key
     */
    public void publish(EmailVerificationRequested event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            send(event);
                        }
                    });
        } else {
            send(event);
        }
    }

    /**
     * Performs the actual hand-off of the event to the Kafka client.
     *
     * <p>To send is issued asynchronously through {@link KafkaTemplate#send};
     * the returned future is completed with the {@code SendResult} on success
     * or with the exception on failure. Both outcomes are only logged — they
     * are never rethrown — so that a Kafka outage cannot propagate back into
     * the caller's flow (D14-A).</p>
     *
     * <p>The synchronous {@code try/catch} covers failures that occur before
     * the record reaches the send buffer, such as a serialization error or a
     * metadata fetch timeout when the broker is unreachable. The
     * {@code whenComplete} callback covers failures reported asynchronously
     * by the client, such as the broker rejecting the record after the
     * request was acknowledged. Because both paths swallow the exception, a
     * failed publishing is only observable through logs (and any metrics derived
     * from them), never through the caller's return value or exceptions.</p>
     *
     * @param event the verification event to send; assumed non-null, as it is
     *              validated by the public entry point
     */
    private void send(EmailVerificationRequested event) {
        try {
            kafkaTemplate.send(TOPIC, event.email(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish verification event for {}", event.email(), ex);
                        } else {
                            log.debug("Published verification event for {} to partition {}",
                                    event.email(), result.getRecordMetadata().partition());
                        }
                    });
        } catch (Exception ex) {
            // Broker down / metadata timeout: must not break the registration (D14-A)
            log.error("Could not hand off verification event for {}", event.email(), ex);
        }
    }
}