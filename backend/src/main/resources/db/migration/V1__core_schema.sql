-- Lokvanta Core Schema (PostgreSQL 16)
CREATE SCHEMA IF NOT EXISTS open_data;

CREATE TABLE IF NOT EXISTS SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID)
);
CREATE UNIQUE INDEX IF NOT EXISTS SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX IF NOT EXISTS SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX IF NOT EXISTS SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);

CREATE TABLE IF NOT EXISTS SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BYTEA NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID)
        REFERENCES SPRING_SESSION(PRIMARY_ID) ON DELETE CASCADE
);

CREATE TABLE departments (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(16) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    default_sla_hours INT NOT NULL DEFAULT 72,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    department_id BIGINT NOT NULL REFERENCES departments(id),
    default_priority VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    sla_hours INT NOT NULL DEFAULT 120
);

CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(180) NOT NULL UNIQUE,
    phone VARCHAR(24),
    password_hash VARCHAR(120) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('CITIZEN', 'OFFICER', 'SUPERVISOR', 'ADMIN')),
    department_id BIGINT REFERENCES departments(id),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    mfa_secret VARCHAR(64),
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    dpdp_consent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE SEQUENCE IF NOT EXISTS complaint_ref_seq START 1000;

CREATE TABLE complaints (
    id BIGSERIAL PRIMARY KEY,
    reference_id VARCHAR(32) NOT NULL UNIQUE,
    citizen_id BIGINT NOT NULL REFERENCES users(id),
    officer_id BIGINT REFERENCES users(id),
    department_id BIGINT NOT NULL REFERENCES departments(id),
    category_id BIGINT NOT NULL REFERENCES categories(id),
    zone VARCHAR(64) NOT NULL,
    ward VARCHAR(120) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (
        status IN ('SUBMITTED','ASSIGNED','IN_PROGRESS','AWAITING_INFORMATION','RESOLUTION_PROPOSED','RESOLVED','REOPENED')
    ),
    priority VARCHAR(16) NOT NULL CHECK (priority IN ('URGENT','HIGH','NORMAL','LOW')),
    sla_due_at TIMESTAMPTZ NOT NULL,
    paused_at TIMESTAMPTZ,
    paused_business_ms BIGINT NOT NULL DEFAULT 0,
    escalation_level INT NOT NULL DEFAULT 0,
    warned_75_at TIMESTAMPTZ,
    proposed_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    rating INT CHECK (rating BETWEEN 1 AND 5),
    external_ref VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_complaints_citizen ON complaints(citizen_id);
CREATE INDEX idx_complaints_officer_status ON complaints(officer_id, status);
CREATE INDEX idx_complaints_sla_due ON complaints(sla_due_at) WHERE resolved_at IS NULL;

CREATE TABLE complaint_events (
    id BIGSERIAL PRIMARY KEY,
    complaint_id BIGINT NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    actor_id BIGINT REFERENCES users(id),
    actor_label VARCHAR(120) NOT NULL,
    action VARCHAR(40) NOT NULL,
    note TEXT NOT NULL,
    is_public BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE attachments (
    id BIGSERIAL PRIMARY KEY,
    complaint_id BIGINT NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    storage_key VARCHAR(255) NOT NULL,
    original_name VARCHAR(180) NOT NULL,
    mime_type VARCHAR(80) NOT NULL,
    size_bytes BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE idempotency_keys (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    complaint_id BIGINT NOT NULL REFERENCES complaints(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE notification_outbox (
    id BIGSERIAL PRIMARY KEY,
    recipient_email VARCHAR(180) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at TIMESTAMPTZ
);

CREATE TABLE portal_bridge_outbox (
    id BIGSERIAL PRIMARY KEY,
    complaint_id BIGINT NOT NULL REFERENCES complaints(id),
    target_portal VARCHAR(40) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_id BIGINT,
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(64) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION prevent_audit_mutation() RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_immutable
BEFORE UPDATE OR DELETE ON audit_logs
FOR EACH ROW EXECUTE FUNCTION prevent_audit_mutation();

-- Seed BBMP-aligned Departments & Categories
INSERT INTO departments (code, name, default_sla_hours) VALUES
('ELC', 'Streetlights & Electrical Dept', 72),
('SWM', 'Solid Waste Management (SWM)', 48),
('RDS', 'Roads & Infrastructure', 72),
('FOR', 'Urban Forestry', 24),
('VET', 'Animal Husbandry & Vet', 120),
('HLT', 'Public Health & Sanitation', 72),
('REV', 'Revenue & Khata', 240),
('SWD', 'Storm Water Drains', 48);

INSERT INTO categories (code, name, department_id, default_priority, sla_hours)
SELECT 'electrical', 'Electrical', id, 'HIGH', 72 FROM departments WHERE code = 'ELC'
UNION ALL
SELECT 'swm', 'Solid Waste (Garbage) Related', id, 'NORMAL', 48 FROM departments WHERE code = 'SWM'
UNION ALL
SELECT 'roads', 'Road Maintenance (Engg)', id, 'HIGH', 72 FROM departments WHERE code = 'RDS'
UNION ALL
SELECT 'forest', 'Forest & Fallen Trees', id, 'URGENT', 24 FROM departments WHERE code = 'FOR'
UNION ALL
SELECT 'veterinary', 'Veterinary & Animal Control', id, 'NORMAL', 120 FROM departments WHERE code = 'VET'
UNION ALL
SELECT 'health', 'Health Dept & Sanitation', id, 'HIGH', 72 FROM departments WHERE code = 'HLT'
UNION ALL
SELECT 'khata', 'E-Khata / Khata Services', id, 'LOW', 240 FROM departments WHERE code = 'REV'
UNION ALL
SELECT 'swd', 'Storm Water Drain (SWD)', id, 'URGENT', 48 FROM departments WHERE code = 'SWD';
