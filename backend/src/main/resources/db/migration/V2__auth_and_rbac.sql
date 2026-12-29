-- Phase 2: Authentication & Role-Based Access Control (RBAC)
-- Does NOT modify V1__init_extensions.sql.

-- 1. USERS
CREATE TABLE users (
    id                UUID         PRIMARY KEY,
    full_name         VARCHAR(150) NOT NULL,
    email             VARCHAR(255) NOT NULL,
    phone             VARCHAR(25)  NULL,
    password_hash     VARCHAR(100) NOT NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETED')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));

-- 2. ROLES (canonical 4 roles only; no OWNER alias)
CREATE TABLE roles (
    id                UUID         PRIMARY KEY,
    name              VARCHAR(30)  NOT NULL,
    description       VARCHAR(255) NOT NULL,
    CONSTRAINT uq_roles_name UNIQUE (name),
    CONSTRAINT chk_roles_canonical CHECK (
        name IN ('CUSTOMER', 'ADMIN', 'THEATRE_OWNER', 'STAFF')
    )
);

INSERT INTO roles (id, name, description) VALUES
    ('11111111-1111-1111-1111-111111111101', 'CUSTOMER',      'Customer discovering movies and booking tickets'),
    ('11111111-1111-1111-1111-111111111102', 'ADMIN',         'Platform administrator'),
    ('11111111-1111-1111-1111-111111111103', 'THEATRE_OWNER', 'Owner managing assigned theatres and shows'),
    ('11111111-1111-1111-1111-111111111104', 'STAFF',         'Staff performing authorized theatre operations');

-- 3. USER_ROLES
CREATE TABLE user_roles (
    user_id           UUID        NOT NULL,
    role_id           UUID        NOT NULL,
    assigned_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE RESTRICT
);

CREATE INDEX idx_user_roles_role ON user_roles (role_id);

-- 4. REFRESH_TOKENS (hashed opaque tokens with rotation & reuse-detection family)
CREATE TABLE refresh_tokens (
    id                UUID         PRIMARY KEY,
    user_id           UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash        CHAR(64)     NOT NULL,
    family_id         UUID         NOT NULL,
    replaced_by_id    UUID         NULL REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    issued_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at        TIMESTAMPTZ  NOT NULL,
    revoked_at        TIMESTAMPTZ  NULL,
    revoke_reason     VARCHAR(40)  NULL CHECK (revoke_reason IN (
                          'ROTATED', 'LOGOUT', 'PASSWORD_RESET',
                          'REUSE_DETECTED', 'ADMIN_REVOKED', 'EXPIRED'
                      )),
    ip_address        VARCHAR(64)  NULL,
    user_agent        VARCHAR(512) NULL,
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_refresh_expiry CHECK (expires_at > issued_at),
    CONSTRAINT chk_refresh_revoke_consistency CHECK (
        (revoked_at IS NULL AND revoke_reason IS NULL)
        OR (revoked_at IS NOT NULL AND revoke_reason IS NOT NULL)
    )
);

CREATE INDEX idx_refresh_tokens_active_user
    ON refresh_tokens (user_id, expires_at)
    WHERE revoked_at IS NULL;

CREATE INDEX idx_refresh_tokens_family
    ON refresh_tokens (family_id);

-- 5. PASSWORD_RESET_TOKENS (hashed single-use expiring tokens)
CREATE TABLE password_reset_tokens (
    id                UUID        PRIMARY KEY,
    user_id           UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash        CHAR(64)    NOT NULL,
    expires_at        TIMESTAMPTZ NOT NULL,
    consumed_at       TIMESTAMPTZ NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_password_reset_hash UNIQUE (token_hash),
    CONSTRAINT chk_password_reset_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_password_reset_active_user
    ON password_reset_tokens (user_id, expires_at)
    WHERE consumed_at IS NULL;
