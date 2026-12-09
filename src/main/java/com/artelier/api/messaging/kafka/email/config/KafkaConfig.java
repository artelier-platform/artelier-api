package com.artelier.api.messaging.kafka.email.config;

import com.artelier.api.user.exception.UserEmailNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * Kafka configuration for the email messaging pipeline.
 *
 * <p>Declares the topics used by the verification email flow and defines the
 * error handling strategy applied to all {@code @KafkaListener} containers
 * that do not declare their own {@link DefaultErrorHandler}. The strategy
 * combines bounded exponential retries for transient failures with
 * deadletter topic (DLT) redirection for messages that cannot be processed
 * successfully within the retry budget.</p>
 *
 * <h2>Topics</h2>
 * <ul>
 *   <li>{@code email-verification} — main topic, 2 partitions, keyed by
 *       recipient email so that events for the same user preserve order.</li>
 *   <li>{@code email-verification.DLT} — deadletter topic, 1 partition,
 *       receives records that exhausted retries or raised a nonretryable
 *       exception.</li>
 * </ul>
 *
 * <h2>Retry policy</h2>
 * <ul>
 *   <li>Up to <b>4 retries</b> per record (5 total attempts including the
 *       initial one).</li>
 *   <li>Exponential backoff starting at <b>2 s</b>, doubling each attempt,
 *       capped at <b>30 s</b> between attempts.</li>
 *   <li>Total time spent retrying a single record is therefore bounded,
 *       preventing a poisoned message from blocking its partition
 *       indefinitely.</li>
 * </ul>
 *
 * <h2>Nonretryable exceptions</h2>
 * <p>Business errors that will never succeed on retry (e.g.,
 * {@link UserEmailNotFoundException}) are registered as
 * <em>nonretryable</em>: the handler sends the record straight to the DLT
 * without wasting the retry budget. This distinguishes permanent failures
 * from transient ones (broker timeouts, provider 5xx, etc.).</p>
 *
 * <h2>Deadletter topic</h2>
 * <p>Records that exhaust retries or raise a nonretryable exception are
 * forwarded to a DLT whose name is the original topic suffixed with
 * {@code .DLT} (e.g., {@code email-verification.DLT}). The DLT partition is
 * chosen by Kafka ({@code -1}), so the original key and headers are preserved
 * for downstream inspection and replay.</p>
 */
@Slf4j
@Configuration
public class KafkaConfig {

    /**
     * Name of the main topic that carries verification email requests.
     */
    private static final String TOPIC = "email-verification";

    /**
     * Suffix appended to the source topic name to derive the deadletter topic.
     */
    private static final String DLT_SUFFIX = ".DLT";

    /**
     * Number of partitions for the main topic. Capped at 2 because Aiven's
     * free Kafka plan rejects topics with more partitions
     * ({@code PolicyViolationException}). It allows up to two consumer
     * instances in the {@code artelier-email-service} group to process records
     * in parallel while preserving per-recipient ordering. If the topic already
     * exists with a different count, {@code KafkaAdmin} tries to resize it, so
     * keep this value equal to what the broker holds.
     */
    private static final int TOPIC_PARTITIONS = 2;

    /**
     * Number of partitions for the DLT. A single partition is sufficient
     * because the DLT is only written to on failure and read manually during
     * incident response or replay.
     */
    private static final int DLT_PARTITIONS = 1;

    /**
     * Replication factor for both topics. Set to 1 for local and single-broker
     * environments; production deployments should override this to at least
     * 3 to tolerate broker failures.
     */
    private static final int REPLICAS = 1;

    /**
     * Number of retries after the initial delivery attempt.
     */
    private static final long MAX_RETRIES = 4L;

    /**
     * Initial backoff interval in milliseconds for the first retry.
     */
    private static final long INITIAL_INTERVAL_MS = 2_000L;

    /**
     * Multiplier applied to the backoff interval after each retry.
     */
    private static final double BACKOFF_MULTIPLIER = 2.0;

    /**
     * Upper bound, in milliseconds, for the backoff interval between retries.
     */
    private static final long MAX_INTERVAL_MS = 30_000L;

    /**
     * Declares the main {@code email-verification} topic.
     *
     * <p>Declaring the topic as a {@link NewTopic} bean allows the Kafka
     * admin client (autoconfigured by Spring Boot when
     * {@code spring.kafka.admin} is on the classpath) to create it at startup
     * if it does not exist. If the topic already exists with a different
     * configuration, the bean is a no-op and the existing configuration is
     * preserved — Kafka does not alter existing topics from a
     * {@code NewTopic} declaration.</p>
     *
     * @return a {@link NewTopic} describing {@code email-verification} with
     *         {@value #TOPIC_PARTITIONS} partitions and a replication factor
     *         of {@value #REPLICAS}
     */
    @Bean
    public NewTopic emailVerificationTopic() {
        return TopicBuilder.name(TOPIC)
                .partitions(TOPIC_PARTITIONS)
                .replicas(REPLICAS)
                .build();
    }

    /**
     * Declares the {@code email-verification.DLT} deadletter topic.
     *
     * <p>The name is derived from the main topic using {@link #DLT_SUFFIX} so
     * that the naming convention stays in sync with
     * {@link #kafkaErrorHandler(KafkaTemplate)}, which computes the DLT name
     * at runtime using the same suffix. A single partition is used because the
     * DLT is only written to on failure and consumed manually during incident
     * response or replay.</p>
     *
     * @return a {@link NewTopic} describing {@code email-verification.DLT}
     *         with {@value #DLT_PARTITIONS} partition and a replication
     *         factor of {@value #REPLICAS}
     */
    @Bean
    public NewTopic emailVerificationDltTopic() {
        return TopicBuilder.name(TOPIC + DLT_SUFFIX)
                .partitions(DLT_PARTITIONS)
                .replicas(REPLICAS)
                .build();
    }

    /**
     * Builds the {@link DefaultErrorHandler} used by the Kafka listener
     * containers of the application.
     *
     * <p>The handler:</p>
     * <ol>
     *   <li>Retries failed records with exponential backoff up to
     *       {@value #MAX_RETRIES} times.</li>
     *   <li>Skips retries entirely for exceptions registered as
     *       nonretryable (currently {@link UserEmailNotFoundException}),
     *       since retrying them cannot change the outcome.</li>
     *   <li>Forwards the record to a {@code <topic>.DLT} deadletter topic
     *       once the retry budget is exhausted or a nonretryable exception
     *       is raised, logging the failure with its key for traceability.</li>
     * </ol>
     *
     * <p>The DLT name is computed from the failing record's topic plus
     * {@link #DLT_SUFFIX}, which keeps the convention consistent with
     * {@link #emailVerificationDltTopic()} for any topic configured in this
     * application, not just {@code email-verification}.</p>
     *
     * @param template the {@link KafkaTemplate} used by the
     *                 {@link DeadLetterPublishingRecoverer} to publish failed
     *                 records to the DLT; typically the autoconfigured
     *                 template, which must be able to serialize the value type
     *                 of the failing records
     * @return a fully configured {@link DefaultErrorHandler}; never
     *         {@code null}
     */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<Object, Object> template) {
        var dltPublisher = new DeadLetterPublishingRecoverer(
                template,
                (rec, ex) -> new TopicPartition(rec.topic() + DLT_SUFFIX, -1)
        );

        ConsumerRecordRecoverer recoverer = (rec, ex) -> {
            log.error("Verification email permanently failed, sending to DLT. key={}", rec.key(), ex);
            dltPublisher.accept(rec, ex);
        };

        var backOff = new ExponentialBackOffWithMaxRetries((int) MAX_RETRIES);
        backOff.setInitialInterval(INITIAL_INTERVAL_MS);
        backOff.setMultiplier(BACKOFF_MULTIPLIER);
        backOff.setMaxInterval(MAX_INTERVAL_MS);

        var handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(UserEmailNotFoundException.class);
        return handler;
    }
}