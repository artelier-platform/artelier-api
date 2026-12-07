package com.artelier.api.messaging.kafka.email.consumer;

import com.artelier.api.integration.mail.service.VerificationMailSender;
import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Kafka consumer responsible for processing {@link EmailVerificationRequested}
 * events from the {@code email-verification} topic and triggering the actual
 * delivery of verification emails.
 *
 * <p>Runs within the {@code artelier-email-service} consumer group, which
 * allows multiple instances of the email service to share the partitions of
 * the topic and scale horizontally. The maximum useful parallelism is bounded
 * by the number of partitions of the topic (3, as declared in
 * {@code KafkaConfig#emailVerificationTopic()}); additional instances beyond
 * that will remain idle.</p>
 *
 * <p>Delegates the email construction and dispatch to
 * {@link VerificationMailSender}; this class contains no business logic of its
 * own beyond consuming and forwarding the event. Keeping the consumer this
 * thin makes the error-handling contract explicit: any exception raised by
 * the delegate is a failure of this consumer and is handled by the Kafka
 * listener container.</p>
 *
 * <h2>Delivery semantics</h2>
 * <p>The listener runs with the default {@code ackMode} ({@code BATCH} in
 * Spring Kafka, which commits offsets after the whole poll batch is
 * processed). Combined with the fact that Kafka guarantees <em>at-least-once</em>
 * delivery, a record may be redelivered if the process crashes between
 * sending the email and committing the offset. In that case the recipient may
 * receive the verification email more than once; this is considered
 * acceptable for verification emails, as the token remains valid until it is
 * consumed or expires. If exactly-once behavior were ever required, an
 * idempotency key would need to be added to the event and checked before
 * sending.</p>
 *
 * <h2>Error handling</h2>
 * <p>Exceptions are not caught here; they propagate to the
 * {@code DefaultErrorHandler} configured in {@code KafkaConfig}, which:</p>
 * <ul>
 *   <li>Retries transient failures (e.g. {@code EmailDeliveryException}) with
 *       exponential backoff, up to the configured retry budget.</li>
 *   <li>Sends not-retryable failures (e.g.
 *       {@code UserEmailNotFoundException}) directly to the
 *       {@code email-verification.DLT} topic without retrying.</li>
 * </ul>
 * <p>This consumer therefore does not need to distinguish between retryable
 * and non-retryable failures; that decision is centralized in the error
 * handler.</p>
 */
@SuppressWarnings("unused")
@Component
@RequiredArgsConstructor
public class EmailVerificationConsumer {

    private final VerificationMailSender verificationMailSender;

    /**
     * Consumes an {@link EmailVerificationRequested} event and sends the
     * corresponding verification email.
     *
     * <p>If {@link VerificationMailSender#sendEmailVerification(String, String)}
     * throws (e.g., the user record no longer exists or the mail provider is
     * unavailable), the exception propagates to the Kafka listener container,
     * which by default retries according to the configured
     * {@code DefaultErrorHandler} and, after exhausting retries, forwards the
     * record to the configured dead-letter topic (if any).</p>
     *
     * <p>This method intentionally has no {@code try/catch}: swallowing an
     * exception here would commit the offset and silently drop the event,
     * defeating the retry and DLT mechanisms. Any handling that needs to
     * happen (logging, metrics) belongs either in the delegate or in the
     * error handler.</p>
     *
     * @param event the verification event to process; guaranteed non-null by
     *              the Kafka deserializer contract
     */
    @KafkaListener(
            topics = "email-verification",
            groupId = "artelier-email-service"
    )
    public void consume(EmailVerificationRequested event) {
        verificationMailSender.sendEmailVerification(
                event.email(),
                event.token()
        );
    }
}