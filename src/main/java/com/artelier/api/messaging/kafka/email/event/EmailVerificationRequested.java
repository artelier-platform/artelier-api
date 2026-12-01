package com.artelier.api.messaging.kafka.email.event;

import java.util.Objects;
import java.util.UUID;

/**
 * Domain event published when a user requests email verification.
 *
 * <p>Carries the minimum information required by downstream consumers (e.g., a
 * queue producer or an asynchronous listener) to build and dispatch a
 * verification email, without coupling the publisher to any specific mail
 * provider or delivery mechanism.</p>
 *
 * <p>Because this is a {@link Record}, instances are immutable and
 * value-based, making them safe to pass across threads and to serialize into
 * a message broker payload.</p>
 *
 * <h2>Serialization</h2>
 * <p>Instances of this record are serialized to JSON by the Kafka producer
 * and deserialized by the consumer. The field names in the JSON payload are
 * derived from the record component names ({@code userId}, {@code email},
 * {@code token}); renaming a component is therefore a <b>breaking change</b>
 * for any consumer that deserializes the old format. Add new components at
 * the end of the record and make them optional (nullable, or backed by a
 * compact constructor that supplies a default) to preserve backward
 * compatibility with in-flight records.</p>
 *
 * <h2>Immutability and validity</h2>
 * <p>The compact constructor enforces non-null, non-blank invariants for all
 * three components. This validation runs on both the producer side (before
 * publishing) and the consumer side (after deserialization), so a malformed
 * event cannot enter the pipeline and a corrupted payload fails fast at the
 * deserializer boundary rather than deep inside {@code VerificationMailSender}.</p>
 *
 * @param userId the identifier of the user who requested verification;
 *               must not be {@code null}
 * @param email  the recipient's email address to which the verification
 *               message will be sent; must not be {@code null} or blank. It
 *               is also used as the Kafka message key by the producer, so it
 *               must be stable and unique per user to preserve per-recipient
 *               ordering
 * @param token  the opaque verification token to be embedded in the
 *               verification link; must not be {@code null} or blank. The
 *               token is expected to be URL-safe, since it is appended to the
 *               verification URL without further encoding
 */
public record EmailVerificationRequested(
        UUID userId,
        String email,
        String token
) {

    /**
     * Compact constructor enforcing the record's invariants.
     *
     * <p>Rejects {@code null} or blank values for {@code email} and
     * {@code token}, and {@code null} for {@code userId}. The exception type
     * is {@link IllegalArgumentException}, which Spring Kafka's
     * {@code ErrorHandlingDeserializer} treats as a deserialization failure
     * and routes to the DLT (if configured) without retrying, since the
     * payload cannot be repaired by retrying.</p>
     *
     * @throws IllegalArgumentException if any component violates its
     *                                  documented constraint
     */
    public EmailVerificationRequested {
        Objects.requireNonNull(userId, "userId must not be null");
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("email must not be null or blank");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token must not be null or blank");
        }
    }
}