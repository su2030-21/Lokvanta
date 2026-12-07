-- Idempotency keys are scoped per user (user A's key must never collide with user B's) and remember the request body.
ALTER TABLE idempotency_keys DROP CONSTRAINT idempotency_keys_pkey;
ALTER TABLE idempotency_keys ADD COLUMN request_hash VARCHAR(64);
ALTER TABLE idempotency_keys ADD PRIMARY KEY (user_id, idempotency_key);
CREATE INDEX idx_idempotency_created ON idempotency_keys (created_at);

-- State-machine invariants the application relies on, enforced by the database as well.
ALTER TABLE complaints ADD CONSTRAINT complaints_pause_ck
    CHECK ((status = 'AWAITING_INFORMATION') = (paused_at IS NOT NULL));
ALTER TABLE complaints ADD CONSTRAINT complaints_resolved_ck
    CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL));
ALTER TABLE complaints ADD CONSTRAINT complaints_rating_ck
    CHECK (rating IS NULL OR status = 'RESOLVED');
-- Reference IDs are generated upper-case, so lookups can use `reference_id = upper(:ref)` and the unique index.
ALTER TABLE complaints ADD CONSTRAINT complaints_reference_upper_ck
    CHECK (reference_id = upper(reference_id));

-- Keep updated_at honest without every statement having to remember it.
CREATE OR REPLACE FUNCTION set_updated_at() RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_complaints_updated_at
BEFORE UPDATE ON complaints
FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Indexes for the hot paths (public track, queues, analytics joins, outbox polling, audit lookups).
CREATE INDEX idx_events_complaint ON complaint_events (complaint_id, created_at);
CREATE INDEX idx_complaints_department ON complaints (department_id);
CREATE INDEX idx_complaints_category ON complaints (category_id);
CREATE INDEX idx_outbox_pending ON notification_outbox (created_at) WHERE status = 'PENDING';
CREATE INDEX idx_portal_outbox_status ON portal_bridge_outbox (status);
CREATE INDEX idx_attachments_complaint ON attachments (complaint_id);
CREATE INDEX idx_audit_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_created ON audit_logs (created_at);

-- Sanity constraints.
ALTER TABLE notification_outbox ADD CONSTRAINT notification_outbox_status_ck
    CHECK (status IN ('PENDING', 'SENT', 'FAILED'));
ALTER TABLE portal_bridge_outbox ADD CONSTRAINT portal_bridge_outbox_status_ck
    CHECK (status IN ('PENDING', 'SENT', 'FAILED'));
ALTER TABLE categories ADD CONSTRAINT categories_sla_hours_ck CHECK (sla_hours > 0);
ALTER TABLE departments ADD CONSTRAINT departments_sla_hours_ck CHECK (default_sla_hours > 0);
ALTER TABLE attachments ADD CONSTRAINT attachments_size_ck CHECK (size_bytes > 0);

-- Audit log: also block TRUNCATE (the row trigger only covers UPDATE/DELETE).
CREATE TRIGGER trg_audit_logs_no_truncate
BEFORE TRUNCATE ON audit_logs
FOR EACH STATEMENT EXECUTE FUNCTION prevent_audit_mutation();

-- Unused since V1.
DROP SCHEMA IF EXISTS open_data;

-- Least-privilege runtime role. Create it once (see docs/OPERATIONS.md); Flyway keeps running as the owner.
-- The role can read/write everything except rewrite or erase audit history.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'lokvanta_app') THEN
        GRANT USAGE ON SCHEMA public TO lokvanta_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO lokvanta_app;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO lokvanta_app;
        REVOKE UPDATE, DELETE, TRUNCATE ON audit_logs FROM lokvanta_app;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO lokvanta_app;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO lokvanta_app;
    END IF;
END
$$;
