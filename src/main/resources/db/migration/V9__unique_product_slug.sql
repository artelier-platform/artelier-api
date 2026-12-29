-- Slugs unique among non-deleted products (deleted ones free their slug)
CREATE UNIQUE INDEX idx_products_slug_not_deleted
    ON products (slug)
    WHERE deleted_at IS NULL;
