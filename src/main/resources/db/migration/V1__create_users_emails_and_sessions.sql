-- ============================================================
-- V1: Users, User Emails, User Sessions, and User Identities
-- ============================================================

-- ============================================================
-- ENUMS
-- ============================================================

-- Application-level authorization roles for users.
CREATE TYPE user_role_enum AS ENUM (
    'ADMIN',
    'BUYER',
    'OWNER'
    );

-- Lifecycle states for user accounts.
CREATE TYPE user_status_enum AS ENUM (
    'PENDING_VERIFICATION',
    'ACTIVE',
    'SUSPENDED'
);

-- Audit reasons explaining why a refresh session was invalidated.
CREATE TYPE session_revocation_reason_enum AS ENUM (
    'USER_LOGOUT',
    'LOGOUT_ALL',
    'PASSWORD_CHANGED',
    'ACCOUNT_SUSPENDED',
    'SESSION_EXPIRED',
    'SECURITY_ACTION',
    'ADMIN_ACTION'
);

-- ============================================================
-- USERS
-- ============================================================

-- Core user profile and account metadata.
CREATE TABLE users (
                       id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    -- Optional public handle; NULL for accounts without a username set.
                       username VARCHAR(40),

    -- BCrypt/Argon2 hash; NULL for OAuth-only accounts without a local password.
                       password_hash VARCHAR(255),

                       first_name VARCHAR(58) NOT NULL,
                       last_name VARCHAR(34) NOT NULL,

                       phone_country_code VARCHAR(4),
                       phone_number VARCHAR(15),

                       profile_image_url VARCHAR(500),
                       profile_image_public_id VARCHAR(255),

                       status user_status_enum NOT NULL
                                           DEFAULT 'PENDING_VERIFICATION',

                       role user_role_enum NOT NULL
                                           DEFAULT 'BUYER',

                       created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                       updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                       CONSTRAINT uk_users_username UNIQUE (username),

    -- Restricts usernames to 1-12 printable ASCII characters without spaces.
                       CONSTRAINT chk_users_username_format
                           CHECK (username IS NULL OR username ~ '^[!-~]{1,40}$'),

                       CONSTRAINT chk_users_first_name
                           CHECK (LENGTH(BTRIM(first_name)) BETWEEN 1 AND 58),

                       CONSTRAINT chk_users_last_name
                           CHECK (LENGTH(BTRIM(last_name)) BETWEEN 1 AND 34),

                       CONSTRAINT chk_users_phone_country_code
                           CHECK (phone_country_code IS NULL OR LENGTH(BTRIM(phone_country_code)) BETWEEN 1 AND 4),

                       CONSTRAINT chk_users_phone_number
                           CHECK (phone_number IS NULL OR LENGTH(BTRIM(phone_number)) BETWEEN 1 AND 15)
);

CREATE INDEX idx_users_status
    ON users(status);

CREATE INDEX idx_users_created_at
    ON users(created_at);

-- Case-insensitive uniqueness guard for usernames.
CREATE UNIQUE INDEX uk_users_username_lower
    ON users (lower(username));

CREATE UNIQUE INDEX uk_users_single_owner
    ON users (role)
    WHERE role = 'OWNER';

-- ============================================================
-- USER EMAILS
-- ============================================================

-- Email addresses associated with a user, supporting verification and a primary address.
CREATE TABLE user_emails (
                             id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                             user_id UUID NOT NULL,

                             email VARCHAR(254) NOT NULL,

                             is_primary BOOLEAN NOT NULL DEFAULT FALSE,

                             is_verified BOOLEAN NOT NULL DEFAULT FALSE,

                             verified_at TIMESTAMPTZ,

                             created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                             CONSTRAINT fk_user_emails_user
                                 FOREIGN KEY (user_id)
                                     REFERENCES users(id)
                                     ON DELETE CASCADE,

                             CONSTRAINT uk_user_emails_email
                                 UNIQUE (email),

    -- Keeps verification flag and timestamp consistent.
                             CONSTRAINT chk_user_emails_verification
                                 CHECK (
                                     is_verified = (verified_at IS NOT NULL)
                                     ),

    -- A primary email must already be verified.
                             CONSTRAINT chk_user_emails_primary_verified
                                 CHECK (
                                     NOT is_primary OR is_verified
                                     )
);

CREATE INDEX idx_user_emails_user_id
    ON user_emails(user_id);

CREATE INDEX idx_user_emails_verified
    ON user_emails(user_id, is_verified);

-- Enforces at most one primary email per user.
CREATE UNIQUE INDEX uk_user_emails_primary
    ON user_emails(user_id)
    WHERE is_primary = TRUE;

-- ============================================================
-- USER SESSIONS
-- ============================================================

-- Tracks refresh-token sessions, token rotation history, expiration, and revocation.
CREATE TABLE user_sessions (
                               id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                               user_id UUID NOT NULL,

                               refresh_token_hash VARCHAR(255) NOT NULL,

    -- Stores the prior hash briefly to support grace/reuse detection on rotation.
                               previous_refresh_token_hash VARCHAR(255),

                               created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                               last_used_at TIMESTAMPTZ,

                               expires_at TIMESTAMPTZ NOT NULL,

                               revoked_at TIMESTAMPTZ,

                               revocation_reason session_revocation_reason_enum,

                               CONSTRAINT fk_user_sessions_user
                                   FOREIGN KEY (user_id)
                                       REFERENCES users(id)
                                       ON DELETE CASCADE,

                               CONSTRAINT uk_user_sessions_refresh_token_hash
                                   UNIQUE (refresh_token_hash),

    -- Revocation timestamp and reason must either both be set or both be NULL.
                               CONSTRAINT chk_user_sessions_revocation
                                   CHECK (
                                       (revoked_at IS NULL) =
                                       (revocation_reason IS NULL)
                                       )
);

CREATE INDEX idx_user_sessions_user_id
    ON user_sessions(user_id);

CREATE INDEX idx_user_sessions_expires_at
    ON user_sessions(expires_at);

-- Partial index for fast lookups of non-revoked sessions.
CREATE INDEX idx_user_sessions_active
    ON user_sessions(user_id, expires_at)
    WHERE revoked_at IS NULL;

-- ============================================================
-- USER IDENTITIES
-- ============================================================

-- External OAuth/OIDC provider links mapped to an internal user account.
CREATE TABLE user_identities (
                                 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                 user_id UUID NOT NULL,

                                 provider VARCHAR(32) NOT NULL,

                                 provider_subject VARCHAR(255) NOT NULL,

                                 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                                 CONSTRAINT fk_user_identities_user
                                     FOREIGN KEY (user_id)
                                         REFERENCES users(id)
                                         ON DELETE CASCADE,

                                 CONSTRAINT uq_user_identities_provider_subject
                                     UNIQUE (provider, provider_subject)
);

CREATE INDEX idx_user_identities_user_id
    ON user_identities(user_id);


-- ============================================================
-- PASSWORD RESET TOKENS
-- ============================================================

-- Tracks password-reset tokens, expiration, and consumption
-- to enforce single-use password-reset operations.
CREATE TABLE password_reset_tokens (
                                       id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                       user_id UUID NOT NULL,

    -- Unique JWT identifier (jti) associated with the reset token.
                                       token_id UUID NOT NULL,

    -- Timestamp after which the reset token can no longer be used.
                                       expires_at TIMESTAMPTZ NOT NULL,

    -- Timestamp indicating successful token consumption.
    -- NULL while the token remains unused.
                                       consumed_at TIMESTAMPTZ,

                                       created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                                       CONSTRAINT fk_password_reset_tokens_user
                                           FOREIGN KEY (user_id)
                                               REFERENCES users(id)
                                               ON DELETE CASCADE,

                                       CONSTRAINT uk_password_reset_tokens_token_id
                                           UNIQUE (token_id)
);

-- Supports lookups of password-reset tokens by user.
CREATE INDEX idx_password_reset_tokens_user_id
    ON password_reset_tokens(user_id);

-- Supports expiration-based cleanup of old token records.
CREATE INDEX idx_password_reset_tokens_expires_at
    ON password_reset_tokens(expires_at);

-- Optimizes lookups of unused tokens by user and expiration.
CREATE INDEX idx_password_reset_tokens_pending
    ON password_reset_tokens(user_id, expires_at)
    WHERE consumed_at IS NULL;

-- ============================================================
-- END PASSWORD RESET TOKENS
-- ============================================================

-- ============================================================
-- END V1
-- ============================================================