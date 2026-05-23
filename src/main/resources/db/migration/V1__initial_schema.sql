-- V1: Initial schema — all core tables
-- Extensions
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "postgis";

-- ─────────────────────────────────────────────
-- USERS
-- ─────────────────────────────────────────────
CREATE TABLE users (
    id                          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    provider                    VARCHAR(20)  NOT NULL,          -- google | facebook
    provider_id                 VARCHAR(255) NOT NULL,
    encrypted_email             BYTEA,
    email_hash                  VARCHAR(64)  UNIQUE,            -- SHA-256 hex
    encrypted_mobile            BYTEA,
    mobile_hash                 VARCHAR(64)  UNIQUE,
    mobile_verified             BOOLEAN      NOT NULL DEFAULT FALSE,
    email_verified              BOOLEAN      NOT NULL DEFAULT FALSE,
    account_status              VARCHAR(30)  NOT NULL DEFAULT 'pending_verification',
    -- pending_verification | active | suspended | deleted
    consent_given_at            TIMESTAMPTZ,
    data_deletion_requested_at  TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_provider UNIQUE (provider, provider_id),
    CONSTRAINT chk_account_status CHECK (account_status IN (
        'pending_verification', 'active', 'suspended', 'deleted'
    ))
);

-- ─────────────────────────────────────────────
-- PROFILES
-- ─────────────────────────────────────────────
CREATE TABLE profiles (
    id                   UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id              UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    display_name         VARCHAR(100),
    date_of_birth        DATE,
    gender               VARCHAR(20),
    religion             VARCHAR(50),
    caste                VARCHAR(100),
    city                 VARCHAR(100),
    state                VARCHAR(100),
    country              VARCHAR(100) DEFAULT 'India',
    latitude             DECIMAL(10, 7),
    longitude            DECIMAL(10, 7),
    bio                  TEXT,
    profile_complete     BOOLEAN      NOT NULL DEFAULT FALSE,
    is_verified          BOOLEAN      NOT NULL DEFAULT FALSE,
    private_data_visible BOOLEAN      NOT NULL DEFAULT TRUE,
    encrypted_photo_url  BYTEA,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_profile_user UNIQUE (user_id)
);

-- ─────────────────────────────────────────────
-- USER CONDITIONS
-- ─────────────────────────────────────────────
CREATE TABLE user_conditions (
    id                UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id           UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    condition_type    VARCHAR(50) NOT NULL,   -- hiv_positive | disability | etc.
    encrypted_detail  BYTEA,
    self_declared_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    verified          BOOLEAN     NOT NULL DEFAULT FALSE,       -- set by admin
    CONSTRAINT chk_condition_type CHECK (condition_type IN (
        'hiv_positive', 'disability', 'other'
    ))
);

-- ─────────────────────────────────────────────
-- REFRESH TOKENS
-- ─────────────────────────────────────────────
CREATE TABLE refresh_tokens (
    id          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,    -- SHA-256 of the raw token
    device_hint VARCHAR(255),
    issued_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked     BOOLEAN     NOT NULL DEFAULT FALSE,
    revoked_at  TIMESTAMPTZ
);

-- ─────────────────────────────────────────────
-- MATCHMAKING REQUESTS
-- ─────────────────────────────────────────────
CREATE TABLE matchmaking_requests (
    id                    UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    sender_id             UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    receiver_id           UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status                VARCHAR(20) NOT NULL DEFAULT 'pending',
    -- pending | accepted | rejected | expired | withdrawn
    snapshot_data         JSONB       NOT NULL,              -- non-PII plaintext snapshot
    encrypted_pii_snapshot BYTEA,                            -- {email, mobile, photo_url}
    expires_at            TIMESTAMPTZ NOT NULL DEFAULT (NOW() + INTERVAL '7 days'),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_sender_receiver UNIQUE (sender_id, receiver_id),
    CONSTRAINT chk_no_self_request CHECK (sender_id <> receiver_id),
    CONSTRAINT chk_request_status CHECK (status IN (
        'pending', 'accepted', 'rejected', 'expired', 'withdrawn'
    ))
);

-- ─────────────────────────────────────────────
-- CONNECTIONS
-- ─────────────────────────────────────────────
CREATE TABLE connections (
    id          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id_a   UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_id_b   UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    request_id  UUID        NOT NULL REFERENCES matchmaking_requests(id),
    status      VARCHAR(20) NOT NULL DEFAULT 'active',        -- active | blocked
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_connection UNIQUE (user_id_a, user_id_b),
    CONSTRAINT chk_canonical_order CHECK (user_id_a < user_id_b),
    CONSTRAINT chk_connection_status CHECK (status IN ('active', 'blocked'))
);

-- ─────────────────────────────────────────────
-- CONNECTION KEYS (per-connection AES key for chat)
-- ─────────────────────────────────────────────
CREATE TABLE connection_keys (
    connection_id  UUID  PRIMARY KEY REFERENCES connections(id) ON DELETE CASCADE,
    encrypted_key  BYTEA NOT NULL    -- per-connection AES key encrypted with master key
);

-- ─────────────────────────────────────────────
-- MESSAGES
-- ─────────────────────────────────────────────
CREATE TABLE messages (
    id             UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    connection_id  UUID        NOT NULL REFERENCES connections(id) ON DELETE CASCADE,
    sender_id      UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    encrypted_content BYTEA   NOT NULL,
    message_type   VARCHAR(20) NOT NULL DEFAULT 'text',       -- text | image
    delivered_at   TIMESTAMPTZ,
    read_at        TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ─────────────────────────────────────────────
-- AUDIT LOG (PII access events)
-- ─────────────────────────────────────────────
CREATE TABLE audit_log (
    id           UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    actor_id     UUID        REFERENCES users(id) ON DELETE SET NULL,
    action       VARCHAR(100) NOT NULL,
    resource     VARCHAR(100),
    resource_id  UUID,
    ip_address   VARCHAR(45),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ─────────────────────────────────────────────
-- INDEXES
-- ─────────────────────────────────────────────
CREATE INDEX idx_profiles_religion ON profiles(religion) WHERE profile_complete = TRUE;
CREATE INDEX idx_profiles_caste    ON profiles(caste)    WHERE profile_complete = TRUE;
CREATE INDEX idx_profiles_dob      ON profiles(date_of_birth);
CREATE INDEX idx_profiles_location ON profiles USING GIST(ST_MakePoint(longitude, latitude))
    WHERE longitude IS NOT NULL AND latitude IS NOT NULL;
CREATE INDEX idx_profiles_verified ON profiles(is_verified) WHERE is_verified = TRUE;

CREATE INDEX idx_matchmaking_receiver ON matchmaking_requests(receiver_id, status);
CREATE INDEX idx_matchmaking_sender   ON matchmaking_requests(sender_id, status);
CREATE INDEX idx_matchmaking_expires  ON matchmaking_requests(expires_at) WHERE status = 'pending';

CREATE INDEX idx_messages_connection  ON messages(connection_id, created_at DESC);
CREATE INDEX idx_refresh_token_user   ON refresh_tokens(user_id) WHERE revoked = FALSE;
CREATE INDEX idx_audit_actor          ON audit_log(actor_id, created_at DESC);

-- ─────────────────────────────────────────────
-- updated_at auto-update trigger
-- ─────────────────────────────────────────────
CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_users_updated_at
    BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TRIGGER trg_profiles_updated_at
    BEFORE UPDATE ON profiles
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TRIGGER trg_matchmaking_updated_at
    BEFORE UPDATE ON matchmaking_requests
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TRIGGER trg_connections_updated_at
    BEFORE UPDATE ON connections
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
