package com.artelier.api.integration.wompi.service.impl;

import com.artelier.api.integration.wompi.service.WompiSignatureValidator;
import com.artelier.api.payment.dto.request.PaymentWebhookRequest;
import com.artelier.api.shared.config.properties.WompiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Validates incoming Wompi payment webhook signatures and replay freshness.
 *
 * <p>Reconstructs the signed payload from the declared transaction properties, webhook timestamp,
 * and configured events secret, then compares the SHA-256 hex digest using constant-time
 * equality.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WompiSignatureValidatorImpl implements WompiSignatureValidator {

    /** Transaction fields that must be present in the signature property list. */
    private static final List<String> REQUIRED_PROPERTIES =
            List.of("transaction.id", "transaction.status", "transaction.amount_in_cents");

    /**
     * Maximum allowed age for incoming webhooks to mitigate replay attacks.
     *
     * <p>Note: the comment references a 24h retry window, while the constant is set to 48 hours.
     */
    private static final Duration MAX_AGE = Duration.ofHours(48);

    private final WompiProperties wompi;

    /**
     * Verifies that the webhook payload is structurally complete, within the allowed age window,
     * and matches the expected SHA-256 checksum.
     *
     * @param request incoming Wompi webhook payload
     * @return {@code true} if the signature and timestamp are valid, {@code false} otherwise
     */
    @Override
    public boolean isValid(PaymentWebhookRequest request) {
        if (request == null
                || request.data() == null
                || request.data().transaction() == null
                || request.signature() == null
                || request.signature().properties() == null
                || request.timestamp() == null) {
            return false;
        }

        try {
            var tx = request.data().transaction();
            var sig = request.signature();

            if (!sig.properties().containsAll(REQUIRED_PROPERTIES) || !isFresh(request.timestamp())) {
                return false;
            }

            // Concatenate signed transaction fields in the order specified by Wompi.
            StringBuilder raw = new StringBuilder();
            for (String prop : sig.properties()) {
                raw.append(resolveProperty(tx, prop));
            }
            raw.append(request.timestamp());
            raw.append(wompi.getEventsKey());

            String computed = sha256Hex(raw.toString());
            String provided = sig.checksum() == null
                    ? ""
                    : sig.checksum().toLowerCase(Locale.ROOT);

            // Constant-time comparison prevents timing side-channel attacks.
            return MessageDigest.isEqual(
                    computed.getBytes(StandardCharsets.UTF_8),
                    provided.getBytes(StandardCharsets.UTF_8));

        } catch (Exception e) {
            log.error("Error validating Wompi webhook signature: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * Checks whether the webhook timestamp falls within {@link #MAX_AGE} of the current time.
     *
     * @param timestamp epoch seconds or milliseconds reported by Wompi
     * @return {@code true} if the event is recent enough to accept
     */
    private boolean isFresh(long timestamp) {
        // Heuristic threshold to distinguish epoch milliseconds from epoch seconds.
        Instant sentAt = timestamp > 10_000_000_000L
                ? Instant.ofEpochMilli(timestamp)
                : Instant.ofEpochSecond(timestamp);
        return sentAt.isAfter(Instant.now().minus(MAX_AGE));
    }

    /**
     * Computes the lowercase hexadecimal SHA-256 digest of a UTF-8 string.
     *
     * @param input raw string to hash
     * @return lowercase hex-encoded SHA-256 digest
     */
    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * Resolves a dotted Wompi signature property path against the webhook transaction object.
     *
     * @param tx transaction payload from the webhook
     * @param prop property identifier declared in {@code signature.properties}
     * @return stringified property value for checksum calculation
     * @throws IllegalArgumentException if the property name is blank or unsupported
     */
    private String resolveProperty(PaymentWebhookRequest.Transaction tx, String prop) {
        if (prop == null || prop.isBlank()) {
            throw new IllegalArgumentException(
                    "Webhook signature property cannot be null or blank");
        }
        return switch (prop) {
            case "transaction.id" -> tx.id();
            case "transaction.status" -> tx.status();
            case "transaction.amount_in_cents" -> String.valueOf(tx.amountInCents());
            default -> throw new IllegalArgumentException(
                    "Unknown webhook signature property: " + prop);
        };
    }
}