-- ============================================================
-- V2: Categories
-- ============================================================

-- Product categories used to organize and browse the catalog.
CREATE TABLE categories (
                            id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Display name shown in the storefront and admin views.
                            name        VARCHAR(100) NOT NULL UNIQUE,
    -- URL-friendly unique identifier for routing and SEO.
                            slug        VARCHAR(120) NOT NULL UNIQUE,
                            description VARCHAR(500),
                            created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    -- Nullable until the category is modified; set by application or trigger.
                            updated_at  TIMESTAMPTZ
);