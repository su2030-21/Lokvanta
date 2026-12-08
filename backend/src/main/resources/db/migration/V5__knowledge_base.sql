-- Public knowledge for the chatbot. Kept apart from private complaint data and from any ML training data.
CREATE TABLE knowledge_items (
    id BIGSERIAL PRIMARY KEY,
    group_key VARCHAR(80) NOT NULL,              -- links the Kannada and English versions of one piece of material
    language CHAR(2) NOT NULL CHECK (language IN ('en', 'kn')),
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    topic VARCHAR(60) NOT NULL,
    source_url TEXT,
    retrieved_at TIMESTAMPTZ,
    last_verified_at TIMESTAMPTZ,
    review_status VARCHAR(12) NOT NULL CHECK (review_status IN ('PLACEHOLDER', 'UNREVIEWED', 'APPROVED', 'REJECTED')),
    translation_kind VARCHAR(10) NOT NULL CHECK (translation_kind IN ('ORIGINAL', 'MACHINE', 'HUMAN')),
    version INT NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (group_key, language)
);

-- Every published replacement keeps the old text, so a bad update can be rolled back.
CREATE TABLE knowledge_item_versions (
    id BIGSERIAL PRIMARY KEY,
    item_id BIGINT NOT NULL REFERENCES knowledge_items(id) ON DELETE CASCADE,
    version INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    review_status VARCHAR(12) NOT NULL,
    replaced_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    replaced_by BIGINT REFERENCES users(id)
);

-- Approved public pages to watch. A source feeds one item; nothing is enabled until a maintainer adds a verified URL.
CREATE TABLE knowledge_sources (
    id BIGSERIAL PRIMARY KEY,
    url TEXT NOT NULL UNIQUE CHECK (url LIKE 'https://%'),
    group_key VARCHAR(80) NOT NULL,
    language CHAR(2) NOT NULL CHECK (language IN ('en', 'kn')),
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    last_checked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- A detected change waits here until an admin approves it; the live item is never edited by the sync job.
CREATE TABLE knowledge_pending (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES knowledge_sources(id) ON DELETE CASCADE,
    new_content TEXT NOT NULL,
    new_hash CHAR(64) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    detected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by BIGINT REFERENCES users(id),
    decided_at TIMESTAMPTZ,
    UNIQUE (source_id, new_hash)
);

CREATE TABLE knowledge_sync_log (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT REFERENCES knowledge_sources(id) ON DELETE SET NULL,
    ok BOOLEAN NOT NULL,
    changed BOOLEAN NOT NULL DEFAULT FALSE,
    detail TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_knowledge_sync_log_created ON knowledge_sync_log (created_at);

