# Operations: database roles, backups, retention

See also [CHATBOT.md](CHATBOT.md) for the chatbot, knowledge review and complaint API notes.

## 1. Database roles (least privilege)

Run migrations as the schema owner; run the app as a role that cannot rewrite or erase the audit log.

```sql
-- once, as a superuser / the database owner
CREATE ROLE lokvanta_app LOGIN PASSWORD '<long random password>';
GRANT CONNECT ON DATABASE lokvanta TO lokvanta_app;
```

Then deploy (Flyway V3 grants the rights automatically when the role exists) with:

| Variable | Value |
|---|---|
| `DB_USER` / `DB_PASSWORD` | `lokvanta_app` credentials (the app) |
| `FLYWAY_USER` / `FLYWAY_PASSWORD` | the owner credentials (migrations only) |

`lokvanta_app` can SELECT/INSERT/UPDATE/DELETE everything except `audit_logs`, where it only has SELECT/INSERT.
Triggers block UPDATE, DELETE and TRUNCATE on `audit_logs` for everyone.

Local dev uses one superuser-ish role (`lokvanta`) and does not need this.

## 2. Connections

- Pool: `DB_POOL_SIZE` (default 10). Keep `instances x pool` below the database's `max_connections`
  (Render's free Postgres allows very few).
- Every connection sets `statement_timeout = 30s`.
- Prod uses `sslmode=require` (encrypted, server certificate not verified). Move to `verify-full` with
  the provider's CA certificate if the host publishes one.

## 3. Backups and recovery targets (proposed, confirm with the owner)

| | Target |
|---|---|
| RPO (data you can lose) | 15 minutes (needs point-in-time recovery) |
| RTO (time to restore) | 2 hours |

- The Render **free** Postgres has no point-in-time recovery and is deleted after a period; use a paid plan
  (with PITR) or schedule `pg_dump` to object storage before real citizens use the system.
- **Restore drill (do before launch, then quarterly):** restore the latest backup into a scratch database,
  start the backend against it, check `/actuator/health`, log in, open one complaint's public track page, and
  confirm `SELECT count(*) FROM audit_logs` matches expectations. Record the time it took.

## 4. Retention

| Data | Rule | Where |
|---|---|---|
| `idempotency_keys` | delete after 48 h | sweeper (automatic) |
| `notification_outbox` | delete SENT rows after N days | with the email sender (not built yet) |
| `audit_logs` | append-only, grows forever | partition by month when it gets large; archive, never delete |
| `complaint_events`, `complaints` | per DPDP retention policy | decide with the owner; anonymise users instead of deleting rows |

## 5. Mail, and running more than one instance

- Mail: set `MAIL_API_KEY` (Resend), `MAIL_FROM` (a verified sender) and `PUBLIC_URL` (the frontend, used in emailed links).
  Without a key, rows wait in `notification_outbox`. Failed sends retry with backoff, 5 attempts, then `FAILED` with `last_error`.
  Citizen notifications go only to verified emails (register sends a verify link; a password reset also verifies).
- Single instance only for now. Before a second instance: `SseHub` keeps live streams in JVM memory (move to Postgres
  LISTEN/NOTIFY or Redis) and `RateLimitFilter`/login buckets are per-JVM (move to a shared store). The mail worker and
  sweeper are already safe with several instances (`SKIP LOCKED` / advisory lock).
- Uploads and phone OTP are not built: the submit page shows no file input and the login page has no OTP tab.
