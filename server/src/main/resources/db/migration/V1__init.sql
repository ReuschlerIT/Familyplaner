-- Familyplaner – Grundschema (läuft unter PostgreSQL und H2 im PostgreSQL-Modus)

CREATE TABLE settings (
    setting_key   VARCHAR(100)  PRIMARY KEY,
    setting_value VARCHAR(2000) NOT NULL
);

CREATE TABLE families (
    id               VARCHAR(36)  PRIMARY KEY,
    name             VARCHAR(200) NOT NULL,
    timezone         VARCHAR(64)  NOT NULL,
    bundesland       VARCHAR(64),
    require_approval BOOLEAN      NOT NULL,
    created_at       BIGINT       NOT NULL
);

CREATE TABLE members (
    id              VARCHAR(36)  PRIMARY KEY,
    family_id       VARCHAR(36)  NOT NULL REFERENCES families (id),
    name            VARCHAR(100) NOT NULL,
    member_role     VARCHAR(16)  NOT NULL,
    color           VARCHAR(16)  NOT NULL,
    avatar_media_id VARCHAR(36),
    birthday        VARCHAR(10),
    email           VARCHAR(254),
    password_hash   VARCHAR(400),
    status          VARCHAR(16)  NOT NULL,
    kid_mode        BOOLEAN      NOT NULL,
    created_at      BIGINT       NOT NULL
);
CREATE UNIQUE INDEX members_email ON members (email);
CREATE INDEX members_family ON members (family_id);

CREATE TABLE devices (
    id              VARCHAR(36)  PRIMARY KEY,
    member_id       VARCHAR(36)  NOT NULL REFERENCES members (id),
    name            VARCHAR(100) NOT NULL,
    refresh_hash    VARCHAR(64),
    refresh_expires BIGINT,
    poll_hash       VARCHAR(64),
    push_endpoint   VARCHAR(1000),
    last_seen       BIGINT       NOT NULL,
    revoked         BOOLEAN      NOT NULL,
    created_at      BIGINT       NOT NULL
);
CREATE INDEX devices_member ON devices (member_id);
CREATE INDEX devices_refresh ON devices (refresh_hash);
CREATE INDEX devices_poll ON devices (poll_hash);

CREATE TABLE invites (
    id           VARCHAR(36)  PRIMARY KEY,
    family_id    VARCHAR(36)  NOT NULL REFERENCES families (id),
    code_hash    VARCHAR(64)  NOT NULL,
    member_role  VARCHAR(16)  NOT NULL,
    prefill_name VARCHAR(100),
    expires_at   BIGINT       NOT NULL,
    used_at      BIGINT,
    used_by      VARCHAR(36),
    created_by   VARCHAR(36)  NOT NULL,
    revoked      BOOLEAN      NOT NULL,
    created_at   BIGINT       NOT NULL
);
CREATE INDEX invites_code ON invites (code_hash);

CREATE TABLE permissions (
    member_id   VARCHAR(36) NOT NULL REFERENCES members (id),
    module_name VARCHAR(32) NOT NULL,
    perm_level  VARCHAR(8)  NOT NULL,
    PRIMARY KEY (member_id, module_name)
);

CREATE TABLE records (
    id          VARCHAR(36) PRIMARY KEY,
    family_id   VARCHAR(36) NOT NULL REFERENCES families (id),
    record_type VARCHAR(40) NOT NULL,
    module_name VARCHAR(32) NOT NULL,
    owner_id    VARCHAR(36) NOT NULL,
    data        TEXT,
    deleted     BOOLEAN     NOT NULL,
    seq         BIGINT      NOT NULL,
    updated_at  BIGINT      NOT NULL,
    updated_by  VARCHAR(36) NOT NULL
);
CREATE INDEX records_family_seq ON records (family_id, seq);
