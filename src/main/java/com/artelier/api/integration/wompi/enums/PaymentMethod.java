package com.artelier.api.integration.wompi.enums;

/**
 * Payment methods currently supported by the Artelier integration with Wompi.
 *
 * <p>The enum name matches the {@code type} value sent by Wompi so the webhook
 * handler can resolve it via a simple name lookup.</p>
 */
public enum PaymentMethod {

    /** Credit or debit card tokenized by Wompi. */
    CARD,

    /** Nequi mobile wallet. */
    NEQUI,

    /** PSE bank transfer (asynchronous, requires redirect). */
    PSE
}