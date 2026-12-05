package com.artelier.api.integration.wompi.util;

import com.artelier.api.shared.config.properties.WompiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Utility component that generates the Wompi integrity signature required to
 * create a payment transaction.
 *
 * <p>The signature is calculated using the SHA-256 hash algorithm over the
 * concatenation of the following values in the exact order:</p>
 *
 * <pre>
 * reference + amountInCents + currency + integritySecret
 * </pre>
 *
 * <p>The integrity secret is sourced from {@link WompiProperties}.</p>
 */
@Component
@RequiredArgsConstructor
public class WompiIntegritySignatureUtil {

    private final WompiProperties wompi;

    /**
     * Generates the Wompi integrity signature required to create a payment
     * transaction.
     *
     * <p>Example:</p>
     *
     * <pre>
     * SHA256(
     *     "ORDER-abc-123" +
     *     "100000" +
     *     "COP" +
     *     "my_wompi_integrity_secret"
     * )
     * </pre>
     *
     * @param reference     unique payment reference that identifies the transaction attempt.
     *                      It must be the exact same reference value that will be sent to
     *                      Wompi when creating the transaction.
     * @param amountInCents transaction amount expressed in the smallest currency unit.
     * @param currency      ISO 4217 currency code used for the transaction.
     * @return a lowercase hexadecimal representation of the SHA-256 hash generated from
     *         the concatenated transaction data and integrity secret.
     * @throws IllegalArgumentException if any argument is null, blank or out of range
     * @throws IllegalStateException    if the SHA-256 algorithm is not available
     */
    public String generate(String reference, Long amountInCents, String currency) {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("The reference cannot be null or empty");
        }
        if (amountInCents == null || amountInCents <= 0) {
            throw new IllegalArgumentException("amountInCents must be greater than 0");
        }
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("currency cannot be null or empty");
        }

        String raw = reference + amountInCents + currency + wompi.getIntegritySecret();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}