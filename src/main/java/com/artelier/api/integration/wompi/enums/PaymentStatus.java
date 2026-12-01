package com.artelier.api.integration.wompi.enums;

/**
 * Lifecycle status of a Wompi payment.
 *
 * <p>Only {@link #PENDING} is non-terminal; the rest are terminal and the
 * webhook handler must not mutate the payment once it reaches them.</p>
 */
public enum PaymentStatus {

    /** Payment created but not yet confirmed by Wompi. */
    PENDING,

    /** Payment approved by Wompi. */
    APPROVED,

    /** Payment rejected by Wompi or the financial institution. */
    DECLINED,

    /** Payment reversed or canceled. */
    VOIDED,

    /** Unexpected processing error. */
    ERROR
}