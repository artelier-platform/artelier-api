package com.artelier.api.integration.wompi.service;


import com.artelier.api.payment.dto.request.PaymentWebhookRequest;

/**
 * Service contract for validating the authenticity of an incoming Wompi
 * webhook request.
 *
 * @see com.artelier.api.integration.wompi.service.impl.WompiSignatureValidatorImpl
 */
public interface WompiSignatureValidator {

    /**
     * Returns whether the request signature matches the checksum computed from
     * the transaction properties declared in the payload and the configured
     * events secret.
     *
     * <p>Any parsing or hashing failure is treated as an invalid signature, so
     * the caller can safely reject the request with {@code 401}.</p>
     *
     * @param request the webhook payload received from Wompi; must not be {@code null}
     * @return {@code true} when the checksum matches; {@code false} otherwise
     */
    boolean isValid(PaymentWebhookRequest request);
}