-- Target database: PostgreSQL (database "bultan"; tests use "bultan_test")

CREATE TABLE app_user (
    id                   BIGSERIAL PRIMARY KEY,
    name                 VARCHAR(120) NOT NULL,
    email                VARCHAR(190) NOT NULL,
    phone                VARCHAR(40),
    address              VARCHAR(255),
    password_hash        VARCHAR(100) NOT NULL,
    role                 VARCHAR(10)  NOT NULL CHECK (role IN ('ADMIN', 'STAFF', 'CLIENT')),
    status               VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    must_change_password BOOLEAN      NOT NULL DEFAULT FALSE,
    photo_url            VARCHAR(500),
    hide_email           BOOLEAN      NOT NULL DEFAULT FALSE,
    hide_phone           BOOLEAN      NOT NULL DEFAULT FALSE,
    hide_address         BOOLEAN      NOT NULL DEFAULT FALSE,
    failed_attempts      INT          NOT NULL DEFAULT 0,
    locked_until         TIMESTAMPTZ,
    last_login_at        TIMESTAMPTZ,
    created_by           BIGINT REFERENCES app_user (id),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_app_user_email ON app_user (lower(email));
CREATE INDEX ix_app_user_role ON app_user (role);

-- Append-only audit trail: who did what, from which IP and where.
CREATE TABLE audit_log (
    id          BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    user_id     BIGINT,
    user_email  VARCHAR(190),
    user_role   VARCHAR(10),
    action      VARCHAR(60)  NOT NULL,
    entity_type VARCHAR(40),
    entity_id   VARCHAR(60),
    outcome     VARCHAR(10)  NOT NULL DEFAULT 'SUCCESS',
    details     TEXT,
    http_method VARCHAR(10),
    path        VARCHAR(300),
    http_status INT,
    ip_address  VARCHAR(64),
    location    VARCHAR(200),
    user_agent  VARCHAR(300)
);
CREATE INDEX ix_audit_log_time ON audit_log (occurred_at DESC);
CREATE INDEX ix_audit_log_user ON audit_log (user_id, occurred_at DESC);
CREATE INDEX ix_audit_log_action ON audit_log (action);

CREATE FUNCTION audit_log_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_log_immutable
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_immutable();

-- One row per editable block of website content (home, about, services, banners, ...).
CREATE TABLE site_content (
    content_key VARCHAR(60) PRIMARY KEY,
    data        JSONB       NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by  BIGINT REFERENCES app_user (id)
);

CREATE TABLE project (
    id         BIGSERIAL PRIMARY KEY,
    title      VARCHAR(100) NOT NULL,
    category   VARCHAR(80)  NOT NULL,
    photo_url  VARCHAR(500) NOT NULL,
    photo_alt  VARCHAR(200) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_project_created ON project (created_at DESC, id DESC);
