# Citizen-support chatbot and complaint APIs

**Status: NOT production-ready.** Missing: verified BBMP/GBA content, human-reviewed Kannada translations, a model provider, and an authorized complaint-status integration with an official BBMP system. See "Blockers".

## How it works
- **Retrieval only, no LLM.** `POST /api/v1/chat/messages` scores the question against `knowledge_items` in Java (keyword/prefix match, Kanglish map, Kannada suffix tolerance) and returns the best item's text plus citations. If nothing matches it returns a fixed fallback with `grounded:false`. The bot never writes to the database and never claims an action happened.
- **Language:** `language` = `en`, `kn` or `auto` (auto = Kannada when ≥30% of letters are Kannada, so mixed text works). If only the other language exists for a topic, the reply says so.
- **Only `APPROVED` and `UNREVIEWED` items are searchable.** `PLACEHOLDER` and `REJECTED` never are. `UNREVIEWED` answers carry a visible "not reviewed" note and UI badge.
- **Complaint status** ("status of my complaint LKV-…") is read from the saved record after an ownership check. Anonymous users are told to sign in; another user's reference ID gets "not found". Message text is never logged.

## Knowledge schema (migration V5)
`knowledge_items` (group_key links the EN and KN version; title, content, topic, language, source_url, retrieved_at, last_verified_at, review_status, origin ORIGINAL|MACHINE), `knowledge_item_versions` (history for rollback), `knowledge_sources` (https only, `enabled` defaults FALSE), `knowledge_pending` (changes awaiting review, unique per source+hash), `knowledge_sync_log`.
Seed data: `backend/src/main/resources/knowledge/seed.json` (Lokvanta's own process, English approved, Kannada **machine-written, UNREVIEWED**) and `placeholders.json` (BBMP topics maintainers must supply; never served).

## Maintainer workflow (admin role, CSRF token required)
1. Register a source: `POST /api/v1/admin/knowledge/sources` `{url, groupKey, language, enabled}`. Use only official pages whose terms allow reuse. robots.txt is honoured; TLS errors are not bypassed.
2. Daily job (02:30 IST, `KnowledgeSync.syncAll`) fetches enabled sources, hashes the text, and on change writes a row to `knowledge_pending`. Re-runs are idempotent. It never edits live items.
3. Review: `GET /api/v1/admin/knowledge/pending`, then `POST …/pending/{id}/approve` (`reviewStatus` APPROVED or UNREVIEWED) or `…/reject`. Approving snapshots the old version.
4. Rollback: `POST /api/v1/admin/knowledge/items/{id}/rollback` restores the previous version. All steps are audit-logged.

## APIs
| Method | Path | Who |
|---|---|---|
| POST | `/api/v1/chat/messages` `{message, language}` | anyone (rate limit 30/min/IP) |
| GET | `/api/v1/knowledge/search?q=&language=` | anyone (same limit) |
| POST/GET | `/api/v1/complaints` | signed-in citizen (create / list own) |
| GET | `/api/v1/complaints/{id}` | owner, or staff allowed on it; others get 404 |
| PUT | `/api/v1/complaints/{id}` | owner, only while SUBMITTED or ASSIGNED; else 409 |
| DELETE | `/api/v1/complaints/{id}` | always 409: complaints are official records |
| POST | `/api/v1/complaints/{id}/status` | staff only; state machine enforced; citizens get 403 |

`{id}` is the public reference ID (e.g. `LKV-2026-ELC-001000-K7F3QX`). Edits and status changes write `audit_logs` (append-only via DB triggers; edits log field names, not text).

## Config
Env vars: `DB_*` (see render.yaml), `CORS_ALLOWED_ORIGINS`, `PUBLIC_URL`, `INTERNAL_ML_KEY`, `ML_SERVICE_URL`, `MAIL_API_KEY`, `MAIL_FROM`. No chatbot-specific secrets exist because there is no model provider.
Migrations: Flyway runs V5 on start; never edit V1–V5 afterwards, add V6+.
Production: HTTPS only, session cookie `Secure; SameSite=None` (already set for prod), CORS limited to the frontend origin.
Scheduled jobs: knowledge sync (02:30 IST), escalation sweeper, mail outbox worker.
Backups/monitoring: see `OPERATIONS.md`. Add an alert on `knowledge_sync_log` failures and on a rising `grounded:false` rate.
Deploy/rollback: deploy via the Render blueprint; roll back the app by redeploying the previous commit. V5 is additive, so older code ignores its tables.

## Data policy
- Retention: complaints and audit logs are kept; deletion/withdrawal is not offered (a WITHDRAWN status would need a new migration and SLA/analytics changes). Personal-data erasure requests need an admin decision.
- Attachments: not implemented; when added, serve only after the same owner/staff check as `GET /complaints/{id}`.

## Blockers before any real launch
1. No verified BBMP/GBA dataset: bbmp.gov.in has an expired certificate, site.bbmp.gov.in timed out, gba.karnataka.gov.in is a JS-only app with unclear reuse terms. Nothing was downloaded; maintainers must supply content.
2. Kannada text is machine-written. A fluent reviewer must approve every item.
3. No model provider, so answers are verbatim item text.
4. Staff-only status changes. Real-time official status needs an authorized BBMP integration.
5. Integration tests (`ComplaintFlowTest`) need Docker and have not been run here.
