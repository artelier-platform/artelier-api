-- ============================================================
-- V7: Banners and Banner Items
-- ============================================================

-- Top-level promotional banner containers (e.g., homepage hero carousels).
CREATE TABLE banners (
                         id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                         is_active BOOLEAN NOT NULL DEFAULT TRUE,
                         created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Supports querying active banners ordered by creation time.
CREATE INDEX idx_banners_active_created
    ON banners(is_active, created_at);

-- ============================================================
-- Banner Items
-- ============================================================

-- Individual slides/entries within a banner, supporting 2D imagery, 3D assets, and CTAs.
CREATE TABLE banner_items (
                              id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                              banner_id UUID NOT NULL,

                              is_active BOOLEAN NOT NULL DEFAULT TRUE,
    -- Display position within the parent banner carousel.
                              sort_order INTEGER NOT NULL DEFAULT 1,

                              title VARCHAR(120),
    -- Controls whether the title is rendered on the storefront.
                              show_title BOOLEAN NOT NULL DEFAULT TRUE,

    -- 2D fallback or primary background media URL.
                              background_image_url VARCHAR(2048),
    -- External asset identifier (e.g., Cloudinary public ID) for cleanup.
                              background_image_cloudinary_id VARCHAR(255),

    -- Optional interactive 3D asset URL (e.g., glTF/GLB).
                              model_3d_url VARCHAR(2048),
    -- External storage identifier for the 3D model asset.
                              model_3d_public_id VARCHAR(255),

                              description VARCHAR(300),
    -- Controls whether the description text is displayed.
                              show_description BOOLEAN NOT NULL DEFAULT FALSE,

    -- Call-to-action (CTA) button configuration.
                              button_label VARCHAR(40),
                              button_url VARCHAR(500),
                              show_button BOOLEAN NOT NULL DEFAULT FALSE,

                              CONSTRAINT fk_banner_items_banner
                                  FOREIGN KEY (banner_id)
                                      REFERENCES banners(id)
                                      ON DELETE CASCADE,

    -- Requires at least one visual backdrop (2D image or 3D model).
                              CONSTRAINT chk_banner_item_background
                                  CHECK (
                                      background_image_url IS NOT NULL
                                          OR model_3d_url IS NOT NULL
                                      )
);

-- Supports ordered slide retrieval for a given banner.
CREATE INDEX idx_banner_items_order
    ON banner_items(banner_id, sort_order);