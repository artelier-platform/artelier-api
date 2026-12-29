-- ============================================================
-- V3: Products and Product Images
-- ============================================================

-- Inventory fulfillment modes for catalog items.
CREATE TYPE stock_type_enum AS ENUM (
    'UNLIMITED',
    'AVAILABLE',
    'MADE_TO_ORDER'
);

-- Catalog products belonging to a category, supporting stock modes and soft deletion.
CREATE TABLE products (
                          id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Restrict deletion so historical orders/references are not orphaned.
                          category_id     UUID            NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
                          name            VARCHAR(150)    NOT NULL,
    -- URL-friendly identifier (consider a unique index if scoped per catalog/tenant).
                          slug            VARCHAR(160)    NOT NULL,
                          description     VARCHAR(500),
    -- Optional long-form artisan/maker narrative.
                          story           TEXT,
                          price           NUMERIC(10,2)   NOT NULL CHECK (price > 0),
                          stock_type      stock_type_enum NOT NULL,
                          stock_quantity  INTEGER,
    -- Indicates whether the item accepts bespoke/custom order requests.
                          is_custom_order BOOLEAN         NOT NULL DEFAULT FALSE,
                          is_active       BOOLEAN         NOT NULL DEFAULT TRUE,
                          created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    -- Soft-delete timestamp; NULL means the product is not deleted.
                          deleted_at      TIMESTAMPTZ,

    -- Enforces stock_quantity presence based on stock_type.
                          CONSTRAINT chk_stock_quantity CHECK (
                              (stock_type = 'AVAILABLE' AND stock_quantity IS NOT NULL AND stock_quantity >= 0)
                                  OR (stock_type IN ('UNLIMITED', 'MADE_TO_ORDER') AND stock_quantity IS NULL)
                              )
);

CREATE INDEX idx_products_category_id ON products(category_id);

-- Partial index for active, non-deleted storefront listings.
CREATE INDEX idx_products_active ON products(is_active)
    WHERE is_active = TRUE AND deleted_at IS NULL;


-- ============================================================
-- Product Images
-- ============================================================

-- Media assets associated with a product, ordered for gallery display.
CREATE TABLE product_images (
                                id            UUID    PRIMARY KEY DEFAULT gen_random_uuid(),
                                product_id    UUID    NOT NULL REFERENCES products(id) ON DELETE CASCADE,
                                url           TEXT    NOT NULL,
    -- External media asset identifier (e.g., Cloudinary public ID) for cleanup.
                                cloudinary_id TEXT,
                                is_primary    BOOLEAN NOT NULL DEFAULT FALSE,
    -- Zero-based display order within the product gallery.
                                sort_order    INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX idx_product_images_product_id
    ON product_images(product_id);

-- Guarantees at most one primary image per product.
CREATE UNIQUE INDEX idx_one_primary_per_product
    ON product_images(product_id)
    WHERE is_primary = TRUE;