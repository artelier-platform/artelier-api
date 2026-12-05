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
import java.util.HexFormat;

/**
 * Default {@link WompiSignatureValidator} implementation that verifies the
 * integrity of incoming Wompi webhook requests using the configured events key.
 *
 * <p>The checksum is computed as:</p>
 * <pre>
 * SHA256(concat(values(properties)) + timestamp + eventsKey)
 * </pre>
 *
 * <p>Where {@code properties} is the ordered list supplied in the payload
 * (e.g. {@code ["transaction.id", "transaction.status",
 * "transaction.amount_in_cents"]}), and {@code values(properties)} resolves
 * each property against the transaction data.</p>
 *
 * <p>The events key is sourced from {@link WompiProperties}.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WompiSignatureValidatorImpl implements WompiSignatureValidator {

    private final WompiProperties wompi;

    /**
     * {@inheritDoc}
     *
     * <p>Any exception during resolution or hashing is logged and treated as an
     * invalid signature, so the caller can safely reject the request.</p>
     */
    @Override
    public boolean isValid(PaymentWebhookRequest request) {
        try {
            var tx = request.data().transaction();
            var sig = request.signature();

            StringBuilder raw = new StringBuilder();
            for (String prop : sig.properties()) {
                raw.append(resolveProperty(tx, prop));
            }
            raw.append(request.timestamp());
            raw.append(wompi.getEventsKey());

            String computed = sha256Hex(raw.toString());
            return computed.equals(sig.checksum());
        } catch (Exception e) {
            log.error("Error validating Wompi webhook signature: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * Computes the lowercase hex representation of the SHA-256 hash of the
     * input string.
     *
     * @param input the raw string to hash; must not be {@code null}
     * @return the lowercase hex digest
     * @throws IllegalStateException if SHA-256 is not available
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
     * Resolves a Wompi signature property name to its value in the transaction.
     *
     * <p>Only the properties Wompi currently uses for signature computation are
     * supported; any other property results in an
     * {@link IllegalArgumentException} so unknown payloads fail closed.</p>
     *
     * @param tx   the transaction payload
     * @param prop the property name declared in the signature
     * @return the resolved value as a string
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