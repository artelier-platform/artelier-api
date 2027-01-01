-- ============================================================
-- V10: Custom orders (request form)
-- ============================================================

CREATE TABLE custom_orders (
    id          UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID          NOT NULL,
    description VARCHAR(2000) NOT NULL,
    status      VARCHAR(30)   NOT NULL DEFAULT 'NEW',
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_custom_orders_user
        FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_custom_orders_status
        CHECK (status IN ('NEW', 'IN_REVIEW', 'ACCEPTED', 'REJECTED', 'COMPLETED'))
);

CREATE INDEX idx_custom_orders_user_id ON custom_orders(user_id);
CREATE INDEX idx_custom_orders_status_created_at ON custom_orders(status, created_at DESC);

CREATE TABLE custom_order_images (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    custom_order_id UUID         NOT NULL,
    url             VARCHAR(500) NOT NULL,
    public_id       VARCHAR(255) NOT NULL,
    sort_order      INTEGER      NOT NULL,

    CONSTRAINT fk_custom_order_images_order
        FOREIGN KEY (custom_order_id) REFERENCES custom_orders(id) ON DELETE CASCADE
);

CREATE INDEX idx_custom_order_images_order_id ON custom_order_images(custom_order_id);

ALTER TABLE custom_orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_order_images ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE, DELETE ON custom_orders, custom_order_images TO artelier_app;

CREATE POLICY owner_access ON custom_orders TO artelier_app
    USING (app_is_privileged() OR user_id = app_user_id())
    WITH CHECK (app_is_privileged() OR user_id = app_user_id());

-- The subquery is itself subject to custom_orders RLS policies.
CREATE POLICY owner_access ON custom_order_images TO artelier_app
    USING (EXISTS (SELECT 1 FROM custom_orders c WHERE c.id = custom_order_images.custom_order_id))
    WITH CHECK (EXISTS (SELECT 1 FROM custom_orders c WHERE c.id = custom_order_images.custom_order_id));
