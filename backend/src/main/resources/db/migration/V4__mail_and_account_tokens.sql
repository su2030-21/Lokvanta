-- Outbox becomes a real queue: retry schedule, error text, and one mail per (complaint, template).
ALTER TABLE notification_outbox
    ADD COLUMN complaint_id BIGINT REFERENCES complaints(id),
    ADD COLUMN template VARCHAR(40),
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN last_error TEXT;

CREATE UNIQUE INDEX uq_outbox_complaint_template ON notification_outbox (complaint_id, template) WHERE complaint_id IS NOT NULL;
DROP INDEX IF EXISTS idx_outbox_pending;
CREATE INDEX idx_outbox_pending ON notification_outbox (next_attempt_at) WHERE status = 'PENDING';

-- Single-use, short-lived tokens for password reset and email verification (only the SHA-256 is stored).
CREATE TABLE account_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purpose VARCHAR(10) NOT NULL CHECK (purpose IN ('RESET', 'VERIFY')),
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_account_tokens_user ON account_tokens (user_id, purpose);
