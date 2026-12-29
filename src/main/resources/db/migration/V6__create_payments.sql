-- ============================================================
-- V6: Payments
-- ============================================================

-- Payment attempts and settlement records for orders processed via Wompi.
CREATE TABLE payments (
                          id                   UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Restrict deletion so financial audit logs remain intact.
                          order_id             UUID          NOT NULL,
    -- External transaction identifier assigned by Wompi once created/submitted.
                          wompi_transaction_id VARCHAR(255),
    -- Unique merchant-generated payment reference used for checkout and webhooks.
                          reference            VARCHAR(255)  NOT NULL,
    -- Provider/application payment status (e.g., PENDING, APPROVED, DECLINED, VOIDED).
                          status               VARCHAR(50)   NOT NULL,
    -- Payment rail reported by the gateway (e.g., CARD, NEQUI, PSE).
                          payment_method       VARCHAR(50),
                          amount               NUMERIC(10,2) NOT NULL CHECK (amount > 0),
    -- Hosted checkout/redirect URL returned to the client to complete payment.
                          redirect_url         TEXT,
    -- Timestamp when payment reached a settled/paid state; NULL until paid.
                          paid_at              TIMESTAMPTZ,
                          created_at           TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

                          CONSTRAINT fk_payments_order
                              FOREIGN KEY (order_id)
                                  REFERENCES orders(id)
                                  ON DELETE RESTRICT,

                          CONSTRAINT uk_payments_reference
                              UNIQUE (reference)
);

CREATE INDEX idx_payments_order_id
    ON payments(order_id);

-- Partial unique index enforces idempotency once Wompi assigns a transaction ID.
CREATE UNIQUE INDEX idx_payments_wompi_transaction
    ON payments(wompi_transaction_id)
    WHERE wompi_transaction_id IS NOT NULL;