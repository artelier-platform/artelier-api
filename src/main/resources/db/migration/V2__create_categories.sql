-- ============================================================
-- V2: Categories
-- ============================================================

CREATE TABLE categories (
                            id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
                            name        VARCHAR(100) NOT NULL UNIQUE,
                            slug        VARCHAR(120) NOT NULL UNIQUE,
                            description VARCHAR(500),
                            created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
                            updated_at  TIMESTAMPTZ
);

INSERT INTO categories (name, slug, description) VALUES
                                                     ('Cerámica',        'ceramica',        'Piezas en cerámica pintadas a mano'),
                                                     ('Madera',          'madera',          'Piezas en madera con detalle artesanal'),
                                                     ('Resina',          'resina',          'Individuales y accesorios en resina'),
                                                     ('Pedido especial', 'pedido-especial', 'Piezas hechas a pedido y personalizadas');