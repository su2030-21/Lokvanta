# Lokvanta — Six-Phase Implementation Plan & Root-Cause Analysis (3-Phases-Plan)

> **Methodology**: Six sequential phases, each broken into small, verifiable 30–60 minute tasks. No phase starts until the previous phase's exit test passes.

---

## 1. Root-Cause Analysis: Why the Previous Frontend (`ResolveSetu`) Failed

From the `ResolveSetu` PRD and Correction Document (`25–27 Nov 2026`), the previous build suffered from **7 concrete root causes** that we will prevent by design in Lokvanta:

1. **Silent `demo.ts` Fallback**: `api.ts` silently returned empty arrays (`[]`) and echo replies whenever `NEXT_PUBLIC_API_BASE_URL` was missing (`frontend/.env.local` absent). **Lokvanta Rule**: No `demo.ts`; missing API URL shows an explicit configuration error.
2. **Floating `AiChatbot` Overlay**: Mounted globally across all shells (`380px` wide), covering buttons and footers on mobile (`<640px`) and distracting from forms. **Lokvanta Rule**: Public help drawer only, full-height sheet on mobile, never mounted on staff/wizard screens.
3. **Header Clutter**: Public header had 5+ links + language + sign-in + CTA; Citizen header had 4 links + language + bell + sign-out + CTA. **Lokvanta Rule**: Strict max 4–5 top-bar items; account menu holds Profile/Language/Sign out.
4. **Overloaded Complaint Form (`11 KB` monolith)**: 4 steps + voice + location picker + AI chip + ward hint all visible at once. **Lokvanta Rule**: Clean 4-step wizard (`<=120` lines per file); optional helpers collapsed inside `<details>`.
5. **Thin Report Pages (`260–955` bytes)**: Supervisor/Admin report pages were thin wrappers missing KPIs. **Lokvanta Rule**: Full KPI breakdown + CSV export built from real SQL aggregations.
6. **No Real-Time Push**: Citizens only saw updates on manual reload. **Lokvanta Rule**: Spring `SseEmitter` (`/api/v1/events`) + frontend `EventSource` auto-refresh.
7. **Unverified Claims & Stale Data**: UI claimed "22 languages" without keys and showed historical BBMP data (ending Aug 2026) as live. **Lokvanta Rule**: Honest freshness labels (`Live` vs `Historical up to <date>`) + real-time NYC 311 & Open-Meteo feeds.

---

## 2. Six-Phase Execution Roadmap

### Phase 1 — Planning (Current)
- **Goal**: Read-only analysis, dataset selection, and 4 foundational documents (`1-PRD.md`, `2-Architecture-and-Rules.md`, `3-Phases-Plan.md`, `4-Design-and-Memory.md`).
- **Exit Gate**: User approves architecture & 6-phase plan. Zero application code generated in Phase 1.

---

### Phase 2 — Backend & Database
*Implement approved architecture only.*

- **Task 2.1 (45m)**: Initialize `backend/` Spring Boot 3.4 (Java 21) + `docker-compose.yml` (PostgreSQL 16 + Redis) + `.gitignore`.
  - *Test*: `docker compose up -d && mvn -q compile` succeeds.
- **Task 2.2 (60m)**: Write Flyway `V1__core_schema.sql` (`users`, `departments`, `categories`, `complaints`, `complaint_events`, `attachments`, `notifications`, `notification_outbox`, `portal_bridge_outbox`, `audit_logs` with append-only trigger, `open_data` schema).
  - *Test*: `mvn spring-boot:run` applies `V1` cleanly with zero Flyway errors.
- **Task 2.3 (60m)**: Implement `ComplaintService` + `SlaCalculator` (business-hours SLA, `Idempotency-Key`, `LKV-2026-<DEPT>-<SEQ>`, `FOR UPDATE SKIP LOCKED` officer assignment, clarification pause/resume).
  - *Test*: Unit tests verify SLA pause math and idempotent duplicate prevention.
- **Task 2.4 (45m)**: Implement `SweeperService` (60s scheduler with `pg_try_advisory_xact_lock`: 75% warn, 100% Level-1 Supervisor, +24h Level-2 Admin, 7-day auto-resolve) + `SseEmitter` (`/api/v1/events`).
  - *Test*: Shortened-SLA integration test triggers Level-1 escalation and emits SSE event.
- **Task 2.5 (45m)**: Implement `AnalyticsService` (KPI SQL queries + CSV export) + `LiveFeedService` (NYC 311 Socrata API + Open-Meteo 30-min sync) + `PortalBridgeService` (Open311 GeoReport v2 + API Setu outbox + Jurisdictional Handoff).
  - *Test*: `GET /api/v1/public/analytics/summary` and `GET /api/open311/v2/services.json` return live JSON.
- **Task 2.6 (30m)**: Implement `OutboxWorker` (Resend/SES email delivery on status change & resolution).
  - *Test*: Resolving a complaint inserts and dispatches an outbox email record.

---

### Phase 3 — Security
*Enforce all 18 security & ops requirements.*

- **Task 3.1 (45m)**: Real Authentication (`AuthController` + `SecurityConfig`): BCrypt(12), `RS_SESSION` HttpOnly cookie, `XSRF-TOKEN`, 5-fail lockout, email verification token, password reset token, `SEED_DEMO=false` in prod, CLI Admin bootstrap + TOTP MFA.
  - *Test*: Invalid login locks after 5 attempts; demo login endpoints do not exist.
- **Task 3.2 (45m)**: RBAC & IDOR Protection: Citizen ownership check returns `404`; Officer `officer_id == me.id()`; Supervisor `department_id` scope; Admin MFA gate.
  - *Test*: Cross-citizen `GET /api/v1/complaints/{id}` returns `404`.
- **Task 3.3 (45m)**: Bucket4j Rate Limiting (Redis/Caffeine) on `/auth/login`, `/register`, `/public/track/**`, `/complaints`, and `/live-data/refresh`.
  - *Test*: 6th `/auth/login` request within 60s returns `429 Too Many Requests`.
- **Task 3.4 (45m)**: File Upload Security: S3/Supabase pre-signed URLs (5-min TTL), MIME + magic-byte + extension allowlist, 5 MB limit, UUID filenames.
  - *Test*: Uploading `.exe` renamed to `.jpg` is rejected with `400`.
- **Task 3.5 (30m)**: Headers, CORS, Validation, Cleanup & Debug Off: Exact-origin CORS, CSP/HSTS/X-Frame-Options/nosniff headers, `@Valid` DTOs, scheduled token cleanup job, `prod` profile disables stack traces & Swagger.
  - *Test*: `curl -I` confirms all security headers; Swagger returns `404` under `SPRING_PROFILES_ACTIVE=prod`.

---

### Phase 4 — AI/ML (Human-in-the-Loop)
- **Task 4.1 (45m)**: `ml/etl_load.py` — Load BBMP (`bbmp-citizen-grievances.csv.gz`), CPCB AQI, IMD climate, and Kaggle GoI grievances into `open_data.*` (dropping PII columns & bad dates).
  - *Test*: Row counts verified in `open_data.*` (`>1.2M` BBMP rows, `>5k` IMD rows).
- **Task 4.2 (45m)**: `ml/train.py` — Temporal split (2020–2025 train, 2026 validate), export `model.joblib` (TF-IDF + LinearSVC category classifier & LightGBM SLA breach risk).
  - *Test*: Macro-F1 `>= 0.85` on top-8 categories; `4/4` sanity probes pass.
- **Task 4.3 (45m)**: `ml/app.py` (FastAPI on `:8090` with `X-Internal-ML-Key`) + Spring Boot Resilience4j 400ms circuit breaker fallback.
  - *Test*: Stopping `:8090` degrades gracefully to deterministic keyword routing with a logged warning and `/actuator/health` indicator.

---

### Phase 5 — Frontend & Integration
*Apply UI/UX Pro Max + Design Contract across 7 interconnected pages.*

- **Task 5.1 (45m)**: Scaffold `frontend/` (Next.js 16, Tailwind 4, Spruce/Terracotta tokens, Plus Jakarta Sans / Inter / JetBrains Mono), strict `api.ts` (zero `demo.ts`), and `sse.ts` `EventSource` hook.
  - *Test*: `npm run build` passes; missing env var shows clear config banner.
- **Task 5.2 (45m)**: Build Shells & Navigation (`PublicShell`, `CitizenShell`, `StaffShell`) + Page 1 (`/` Landing) + Page 2 (`/track` Live Tracker).
  - *Test*: Responsive check at `375px`, `768px`, `1280px`; zero overlapping overlays.
- **Task 5.3 (45m)**: Build Page 3 (`/login` & `/register` with DPDP consent + MFA prompt, zero dummy buttons).
  - *Test*: Real registration, verification, and role-based redirect work end-to-end.
- **Task 5.4 (60m)**: Build Page 4 (`/submit` 4-step wizard with collapsed optional ML suggestion & autosave + `Idempotency-Key`) + Page 5 (`/citizen` dashboard with SSE live updates, clarification reply, `Accept & Rate 1-5` / `Reopen`).
  - *Test*: Full citizen submit -> track -> verify flow works without page reload.
- **Task 5.5 (60m)**: Build Page 6 (`/staff` Officer & Supervisor workspace: SLA countdowns, `Ask Citizen`, `Propose Resolution`, Level-1 escalations) + Page 7 (`/admin` & `/analytics`: live NYC 311 + Open-Meteo + KPI charts + CSV export + portal handoff).
  - *Test*: All 7 pages interconnected with zero dead links and `< 3s` load time.

---

### Phase 6 — Testing & Deployment
- **Task 6.1 (45m)**: Backend Testcontainers PostgreSQL integration suite (Auth, IDOR 404, Rate Limit 429, SLA Pause, Sweeper Escalation, Outbox).
  - *Test*: `mvn test` passes 100%.
- **Task 6.2 (45m)**: Frontend Playwright E2E + Accessibility/Lighthouse audit (keyboard-only navigation, 4.5:1 contrast, `375/768/1280px` screenshots).
  - *Test*: All E2E specs pass; Lighthouse Accessibility `>= 90`.
- **Task 6.3 (60m)**: Production Deployment (`SEED_DEMO=false`, `SPRING_PROFILES_ACTIVE=prod`, HTTPS, CORS, S3, Resend/SES, live Postgres + Redis) + smoke test on live URL.
  - *Test*: Live HTTPS URL serves all 7 pages, real-time SSE, and live datasets in `< 3s`.
