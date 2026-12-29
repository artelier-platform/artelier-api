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
@Slf4j
@Component
@RequiredArgsConstructor
public class WompiSignatureValidatorImpl implements WompiSignatureValidator {
    private static final List<String> REQUIRED_PROPERTIES =
            List.of("transaction.id", "transaction.status", "transaction.amount_in_cents");
    /** Wompi retries for up to 24h; anything older than this is treated as a replay. */
    private static final Duration MAX_AGE = Duration.ofHours(48);
    private final WompiProperties wompi;
    @Override
    public boolean isValid(PaymentWebhookRequest request) {
        try {
            var tx = request.data().transaction();
            var sig = request.signature();
            if (!sig.properties().containsAll(REQUIRED_PROPERTIES) || !isFresh(request.timestamp())) {
                return false;
            }
            StringBuilder raw = new StringBuilder();
            for (String prop : sig.properties()) {
                raw.append(resolveProperty(tx, prop));
            }
            raw.append(request.timestamp());
            raw.append(wompi.getEventsKey());
            String computed = sha256Hex(raw.toString());
            return MessageDigest.isEqual(
                    computed.getBytes(StandardCharsets.UTF_8),
                    sig.checksum().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.error("Error validating Wompi webhook signature: {}", e.getMessage(), e);
            return false;
        }
    }
    private boolean isFresh(long timestamp) {
        Instant sentAt = timestamp > 10_000_000_000L
                ? Instant.ofEpochMilli(timestamp)
                : Instant.ofEpochSecond(timestamp);
        return sentAt.isAfter(Instant.now().minus(MAX_AGE));
    }
    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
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
