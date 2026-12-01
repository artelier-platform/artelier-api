package com.artelier.api.order.enums;

/**
 * Lifecycle states of an {@link com.artelier.api.order.entity.Order}.
 *
 * <p>Transitions:</p>
 * <ul>
 *   <li>Creation → {@link #PENDING_PAYMENT}</li>
 *   <li>{@code PENDING_PAYMENT} → {@link #PROCESSING} when a Wompi transaction
 *       is created</li>
 *   <li>{@code PROCESSING} → {@link #PAID} when the Wompi webhook reports
 *       {@code APPROVED}</li>
 *   <li>{@code PROCESSING} → {@code PENDING_PAYMENT} when the webhook reports
 *       {@code DECLINED} or {@code VOIDED}</li>
 *   <li>{@code PAID} → {@link #SHIPPED} triggered manually by an admin</li>
 *   <li>{@code PENDING_PAYMENT} → {@link #CANCELLED} triggered manually by the
 *       buyer who owns the order</li>
 * </ul>
 */
public enum OrderStatus {

    /** Order created, awaiting payment confirmation. */
    PENDING_PAYMENT,

    /** Payment approved by Wompi; order can be shipped by an admin. */
    PAID,

    /** Payment initiated; awaiting the asynchronous Wompi confirmation. */
    PROCESSING,

    /** Order shipped by an admin. */
    SHIPPED,

    /** Order cancelled by the buyer while pending payment. */
    CANCELLED
}