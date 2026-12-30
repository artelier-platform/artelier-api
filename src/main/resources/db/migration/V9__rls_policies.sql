-- ============================================================
-- V9: Row-Level Security (RLS) policies
-- ============================================================

-- No password here: LOGIN is enabled manually per environment.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'artelier_app') THEN
CREATE ROLE artelier_app NOLOGIN;
END IF;
END $$;

GRANT USAGE ON SCHEMA public TO artelier_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON
    users, user_emails, user_sessions, user_identities,
    categories, products, product_images, banners, banner_items,
    orders, order_items, payments, reviews, password_reset_tokens
    TO artelier_app;

-- Reads the current application user UUID from the session GUC (empty string -> NULL).
CREATE FUNCTION app_user_id() RETURNS uuid LANGUAGE sql STABLE AS
$$ SELECT NULLIF(current_setting('app.user_id', true), '')::uuid $$;

-- Returns true when the session role GUC is an elevated role (ADMIN or SYSTEM).
CREATE FUNCTION app_is_privileged() RETURNS boolean LANGUAGE sql STABLE AS
$$ SELECT COALESCE(current_setting('app.role', true) IN ('OWNER', 'ADMIN', 'SYSTEM'), false) $$;

-- Auth flows (login, registration, verification) and public catalog require
-- unauthenticated access; authorization remains enforced in Spring Security.
CREATE POLICY app_all ON users           TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON user_emails     TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON user_sessions   TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON user_identities TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON categories      TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON products        TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON product_images  TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON banners         TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON banner_items    TO artelier_app USING (true) WITH CHECK (true);
CREATE POLICY app_all ON password_reset_tokens TO artelier_app USING (true) WITH CHECK (true);

-- Private data: restricted to the owning user, an admin, or a system process.
CREATE POLICY owner_access ON orders TO artelier_app
    USING (app_is_privileged() OR user_id = app_user_id())
    WITH CHECK (app_is_privileged() OR user_id = app_user_id());

-- The subquery is itself subject to orders RLS policies.
CREATE POLICY owner_access ON order_items TO artelier_app
    USING (EXISTS (SELECT 1 FROM orders o WHERE o.id = order_items.order_id))
    WITH CHECK (EXISTS (SELECT 1 FROM orders o WHERE o.id = order_items.order_id));

CREATE POLICY owner_access ON payments TO artelier_app
    USING (EXISTS (SELECT 1 FROM orders o WHERE o.id = payments.order_id))
    WITH CHECK (EXISTS (SELECT 1 FROM orders o WHERE o.id = payments.order_id));

-- Reviews: public read access, write access restricted to the author.
CREATE POLICY read_all ON reviews FOR SELECT TO artelier_app USING (true);
CREATE POLICY author_write ON reviews TO artelier_app
    USING (user_id = app_user_id())
    WITH CHECK (user_id = app_user_id());