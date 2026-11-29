# Lokvanta — 00 Master Plan

## 1. Project Summary
**Lokvanta** is a centralized, real-time **Digital Complaint & Grievance Management System** (aligned with Unified Mentor & Consumer Helpline / CPGRAMS standards). Citizens register complaints with evidence, track live progress via Server-Sent Events (SSE), and verify resolution, while Officers, Supervisors, and Admins manage queues with an Honest SLA Clock and automatic 3-level escalation.

---

## 2. High-Level User Flows (All Roles)

### A. Citizen Registration, Submission & Closure
1. **Landing & Auth**: Guest lands on `/` -> clicks **Sign Up** (`/register`) or **Track** (`/track`). Citizen registers with Email + Password + DPDP consent (or optional **Twilio Verify** SMS OTP; email remains required for outbox receipts), verifies account, and reaches `/citizen`.
2. **Submit**: Citizen opens `/submit` (4-step wizard), selects BBMP category & zone/ward, uploads optional photo/PDF, reviews, and submits with `Idempotency-Key` -> receives `LKV-2026-DEPT-######`.
3. **Auto-Assignment**: System computes business-hours SLA (`URGENT` 24h, `HIGH` 72h, `NORMAL` 120h, `LOW` 240h) and assigns the least-loaded active Officer in that department via `FOR UPDATE SKIP LOCKED`.
4. **Clarification Pause & Reopen**:
   - If Officer clicks `Ask Citizen` (`AWAITING_INFORMATION`), `paused_at` is recorded and the SLA clock pauses. When Citizen replies on `/citizen`, elapsed paused business hours are added back to `sla_due_at`.
   - When Officer clicks `Propose Resolution` (`RESOLUTION_PROPOSED`), Citizen receives live SSE + email alert and either clicks **`Accept & Rate (1–5)`** (`RESOLVED`) or **`Not Fixed -> Reopen`** (`REOPENED`, returning to the assigned Officer/Supervisor with SLA resumed).

### B. Supervisor, Admin & Automated Escalation Flows
5. **Automated Escalation (`SweeperService`)**: Every 60s under `pg_try_advisory_xact_lock`, warns Officer at 75% SLA, escalates to **Supervisor (Level 1)** at 100% breach, escalates to **Admin (Level 2)** at +24h post-breach, and auto-resolves 7 quiet days after `RESOLUTION_PROPOSED`.
6. **Supervisor Flow (`/staff`)**: Logs in with Email + Password -> views team load & Level-1 escalations -> reassigns overloaded/breached tickets within their department.
7. **Admin Flow (`/admin`)**: Logs in with Email + Password + mandatory **TOTP MFA** -> manages departments/SLAs, sends SHA-256 single-use staff invite links (72h expiry), resolves Level-2 escalations, and exports KPIs/audit logs.

---

## 3. Main Features for Version 1 (MVP)
- **7 Logical Interconnected Pages** (9 routes):
  1. `/` (Public Landing)
  2. `/track` (Public Live SSE Tracker)
  3. `/login` & `/register` (Auth + Twilio Verify OTP + DPDP Consent)
  4. `/submit` (4-Step Wizard)
  5. `/citizen` (Citizen Dashboard & Verification)
  6. `/staff` (Officer & Supervisor Workspace)
  7. `/admin` & `/analytics` (Admin Governance & BBMP/Live Analytics)
- **Real Authentication & Security**: BCrypt(12) passwords, optional Twilio Verify SMS OTP for Citizens, zero dummy logins (`SEED_DEMO=false` in prod), Admin TOTP MFA, Bucket4j rate limiting, IDOR `404` checks, CORS/CSP/HSTS headers, `.env` secrets.
- **Complaint Lifecycle**: 4-step wizard, `Idempotency-Key`, S3 pre-signed uploads, Honest SLA Clock, 3-level escalation, citizen-verified closure.
- **Real-Time & Data**: Spring `SseEmitter` (`/api/v1/events`), email outbox, **1.23M-row BBMP dataset** (`open_data` schema) + live Open-Meteo & NYC 311 feeds, CSV export, Open311 GeoReport v2 discovery.
- **Assistive Baseline AI (Optional, Human-in-the-Loop)**: `TF-IDF + LinearSVC` category suggestion only (collapsed in Step 1, 400ms circuit breaker fallback; never required for any core step).

---

## 4. Features Deliberately Excluded from Version 1
- **Native iOS / Android mobile apps** (responsive web covers mobile).
- **Multilingual UI & Dynamic NMT** (22 Scheduled Languages via `next-intl` + Bhashini NMT deferred to post-v1).
- **Voice-Assisted Complaint Registration** (Indic ASR / SpeechRecognition deferred to post-v1).
- **Deep Learning (`IndicBERT`)** in v1 (start with `TF-IDF + LinearSVC` baseline).
- **Heavy microservices, Kafka, or Kubernetes** (clean **Modular Monolith** instead).
- **Live write-access to CPGRAMS / NCH** without government API Setu credentials (use Open311 + Jurisdictional Handoff link).

---

## 5. Core Database Schema Summary (PostgreSQL 16)
- `users`: `id`, `email`, `phone`, `password_hash`, `role` (`CITIZEN|OFFICER|SUPERVISOR|ADMIN`), `department_id`, `mfa_secret`, `failed_attempts`, `locked_until`, `dpdp_consent_at`.
- `departments` & `categories`: `id`, `code`, `name`, `default_sla_hours` (seeded from top 8 BBMP categories & 8 zones).
- `complaints`: `id`, `reference_id` (`LKV-2026-DEPT-######`), `citizen_id`, `officer_id`, `department_id`, `category_id`, `zone`, `ward`, `title`, `description`, `status` (`SUBMITTED|ASSIGNED|IN_PROGRESS|AWAITING_INFORMATION|RESOLUTION_PROPOSED|RESOLVED|REOPENED`), `priority`, `sla_due_at`, `paused_at`, `paused_business_ms`, `escalation_level`, `rating`, `created_at`, `resolved_at`.
- `complaint_events`, `attachments`, `notification_outbox`, `idempotency_keys`, `audit_logs` (append-only trigger blocking `UPDATE`/`DELETE`).
- `open_data.bbmp_grievances` (isolated schema — never mixed with citizen PII).

---

## 6. Core API Endpoints & Request/Response Examples

- **Register Citizen**: `POST /api/v1/auth/register`
  ```json
  // Request
  { "name": "Ananya Deshmukh", "email": "ananya@example.in", "phone": "+919845011234", "password": "...", "dpdpConsent": true }
  // Response 201
  { "userId": "u_101", "role": "CITIZEN", "verificationRequired": true }
  ```
- **Submit Complaint**: `POST /api/v1/complaints` (Header: `Idempotency-Key: <uuid>`)
  ```json
  // Request
  { "categoryId": "cat_roads", "zone": "East", "ward": "Ward 111 - Shantala Nagar", "title": "Waterlogged pothole on MG Road", "description": "Near Metro Pillar 48..." }
  // Response 201
  { "id": "c_501", "referenceId": "LKV-2026-RDS-000142", "status": "ASSIGNED", "slaDueAt": "2026-12-01T17:30:00Z" }
  ```
- **Public Track (Non-PII)**: `GET /api/v1/public/track/LKV-2026-RDS-000142`
  ```json
  // Response 200
  { "referenceId": "LKV-2026-RDS-000142", "department": "Roads & Infrastructure", "status": "IN_PROGRESS", "slaDueAt": "2026-12-01T17:30:00Z", "escalationLevel": 0, "timeline": [] }
  ```
- **Officer Status Update**: `PATCH /api/v1/staff/complaints/{id}/status`
  ```json
  // Request
  { "status": "AWAITING_INFORMATION", "remarks": "Please share nearest landmark." }
  // Response 200
  { "id": "c_501", "status": "AWAITING_INFORMATION", "slaPaused": true }
  ```
- **Live SSE Stream**: `GET /api/v1/events` -> `event: complaint-updated`, `data: {"referenceId":"LKV-2026-RDS-000142","status":"RESOLUTION_PROPOSED"}`
- **ML Category Suggestion (Internal)**: `POST /internal/ml/predict-complaint` (Header: `X-Internal-ML-Key`)
  ```json
  // Request / Response
  { "text": "Streetlight not working near Indiranagar" } -> { "department": "Electrical", "confidence": 0.91 }
  ```

---

## 7. Beginner-Friendly MVP Tech Stack & Folder Structure
- **Frontend**: Next.js 16 (App Router), TypeScript, **Tailwind CSS + shadcn/ui** (UI/UX Pro Max: Spruce `#0F4C4C` / Terracotta `#B5502B`).
- **Backend**: Java 21, Spring Boot 3.4 (Modular Monolith), `JdbcClient`, Flyway, Spring Security, `SseEmitter`.
- **Database**: PostgreSQL 16 (Docker locally) + Redis (Bucket4j rate limits & cache).
- **ML Service**: Python 3.12, `pandas`, `scikit-learn`, `joblib`, FastAPI.
- **Deployment**: Vercel (Frontend) + Railway / Render / AWS (Backend + Postgres).

```text
Lokvanta/
├── docs/                  # Master plan, 5 phase docs, PRDs, PDFs
├── data/raw/              # Downloaded BBMP, NYC 311, CFPB, Open-Meteo datasets
├── ml/                    # Python dataset scripts, training, FastAPI :8090
├── backend/               # Spring Boot 3.4 + Flyway + Docker Compose + .env.example
└── frontend/              # Next.js 16 + Tailwind + shadcn/ui + .env.local.example
```

---

## 8. Order of the 5 Phases & Progress Checklist
- [ ] **Phase 1**: [phase-1-project-plan.md](file:///c:/Users/Suhan/Desktop/Lokvanta/docs/phase-1-project-plan.md) — Create `.gitignore`, `backend/.env.example`, `frontend/.env.local.example`, verify runtimes.
- [ ] **Phase 2**: [phase-2-data-and-model-training.md](file:///c:/Users/Suhan/Desktop/Lokvanta/docs/phase-2-data-and-model-training.md) — BBMP data quality report, cleaning, baseline `TF-IDF + LinearSVC` model, FastAPI `/predict`.
- [ ] **Phase 3**: [phase-3-backend-api.md](file:///c:/Users/Suhan/Desktop/Lokvanta/docs/phase-3-backend-api.md) — Postgres + Flyway, Auth/Security, SLA + Escalations, SSE, Analytics & Open311.
- [ ] **Phase 4**: [phase-4-frontend-ui.md](file:///c:/Users/Suhan/Desktop/Lokvanta/docs/phase-4-frontend-ui.md) — UI/UX Pro Max + shadcn/ui across all 7 logical pages.
- [ ] **Phase 5**: [phase-5-integration-testing-deployment.md](file:///c:/Users/Suhan/Desktop/Lokvanta/docs/phase-5-integration-testing-deployment.md) — Integration tests, Playwright responsive/a11y checks, production deploy.
