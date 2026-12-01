package com.artelier.api.catalog.enums;

/**
 * Strategy used by the catalog to track stock for a product.
 *
 * <p>The behavior is enforced by
 * {@link com.artelier.api.order.service.impl.OrderServiceImpl}: only finite
 * stock types are validated and decremented when an order is created.</p>
 */
public enum StockType {

    /** Stock is not tracked; the product is always available. */
    UNLIMITED,

    /** Stock is tracked and decremented on order creation. */
    AVAILABLE,

    /** Stock is tracked, but items are produced on demand. */
    MADE_TO_ORDER
}