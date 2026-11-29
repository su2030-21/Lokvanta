# Phase 3 — Backend API & Database (MVP Modular Monolith)

## Objective
Build the **Spring Boot 3.4 + PostgreSQL 16 + Redis** backend API with real authentication, role-based access control, Honest SLA escalation, live SSE updates, S3 pre-signed uploads, and analytics endpoints.

## Prerequisites
- Phase 1 & Phase 2 complete.
- JDK 21, Maven 3.9+, and Docker Desktop running.

## Step-by-Step Guide
1. **Start Database & Cache**: Create `backend/docker-compose.yml` for PostgreSQL 16 and Redis, and run `docker compose up -d`.
2. **Database Schema (`V1__core_schema.sql`)**: Create `users`, `departments`, `categories`, `complaints`, `complaint_events`, `attachments`, `notifications`, `notification_outbox`, `portal_bridge_outbox`, `audit_logs` (with append-only trigger), and `open_data` tables. Seed realistic BBMP departments & zones (no `Test`/`Dummy` rows).
3. **Real Auth & Security (`SecurityConfig` + `AuthController`)**:
   - Real BCrypt(12) passwords, `RS_SESSION` HttpOnly cookie, `XSRF-TOKEN`, 5-fail lockout, email verification, and optional **Twilio Verify** SMS OTP for Citizens (no dummy login).
   - Bucket4j rate limits (`5/min` login, `30/min` public track, `10/min` complaint submit).
   - Exact-origin CORS, CSP/HSTS/X-Frame-Options/nosniff headers, and debug/Swagger off in `prod`.
4. **Complaints, Honest SLA & Escalations**:
   - `POST /api/v1/complaints` with `Idempotency-Key`, auto-ID `LKV-2026-DEPT-######`, and `FOR UPDATE SKIP LOCKED` officer assignment.
   - `AWAITING_INFORMATION` pauses SLA; citizen reply resumes it.
   - `SweeperService` (every 60s via `pg_try_advisory_xact_lock`): 75% warn -> 100% Level 1 (Supervisor) -> +24h Level 2 (Admin) -> 7 quiet days auto-resolve.
5. **Live SSE, Uploads & Analytics**:
   - `GET /api/v1/events` (`SseEmitter`) pushes live status/notification updates.
   - Pre-signed S3 PUT/GET URLs (5-min TTL, MIME + magic-byte check, max 5 MB).
   - `AnalyticsService` serves KPIs, CSV export, and live Open-Meteo / NYC 311 feeds + Open311 `/api/open311/v2/services.json`.

## Exact Folder & File Structure
```text
backend/
├── docker-compose.yml
├── pom.xml
└── src/main/
    ├── java/com/lokvanta/
    │   ├── auth/            # AuthController, TwilioVerifyService, RateLimitFilter
    │   ├── complaints/      # ComplaintController, ComplaintService, SlaCalculator, SseHub
    │   ├── escalations/     # SweeperService
    │   ├── analytics/       # AnalyticsController, LiveFeedService, CsvExporter
    │   ├── portalbridge/    # Open311Controller, PortalOutboxWorker
    │   └── common/          # SecurityConfig, GlobalExceptionHandler, AuditService
    └── resources/
        ├── application.yml
        └── db/migration/V1__core_schema.sql
```

## Commands to Run
```powershell
cd backend
docker compose up -d
mvn spring-boot:run
```
- `docker compose up -d`: Starts local PostgreSQL 16 (`:5432`) and Redis (`:6379`).
- `mvn spring-boot:run`: Runs Flyway `V1` migrations and starts the API on `http://localhost:8080`.

## Code Requirements
- Use parameterized `JdbcClient` queries only (zero SQL string concatenation).
- Return `404 Not Found` (never `403`) if a citizen requests another citizen's complaint ID.
- Wrap ML `:8090` calls in a 400ms timeout with deterministic keyword fallback.

## Acceptance Criteria
- [ ] Flyway `V1` applies cleanly on startup.
- [ ] `POST /api/v1/auth/login` locks after 5 failures and returns `429` on rate-limit breach.
- [ ] `GET /api/v1/public/track/{id}` returns status/timeline without PII.
- [ ] `GET /api/v1/events` streams SSE events on status update.

## Common Beginner Mistakes & How to Avoid Them
- **Mistake**: Using `CORS allowedOrigins("*")` with cookies. **Fix**: Set exact `CORS_ALLOWED_ORIGINS=http://localhost:3000`.
- **Mistake**: Letting officers close tickets directly. **Fix**: Enforce `RESOLUTION_PROPOSED -> citizen Accept` state machine.

## Phase 3 Checklist
- [ ] Postgres + Redis running
- [ ] Auth, RBAC, Rate Limits, Headers verified
- [ ] SLA Pause + Sweeper + SSE working
- [ ] Analytics + Open311 endpoints responding
