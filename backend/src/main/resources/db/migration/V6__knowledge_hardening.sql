-- Source URLs on items must be https; the sync job remembers the last page hash so an unchanged page is not "a change";
-- one snapshot per item version stops concurrent approvals writing duplicates.
ALTER TABLE knowledge_items ADD CONSTRAINT knowledge_items_source_url_https_ck CHECK (source_url IS NULL OR source_url LIKE 'https://%');
ALTER TABLE knowledge_sources ADD COLUMN last_hash CHAR(64);
ALTER TABLE knowledge_item_versions ADD CONSTRAINT knowledge_item_versions_item_version_uk UNIQUE (item_id, version);
