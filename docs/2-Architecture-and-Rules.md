# Lokvanta — Architecture & Security Rules (2-Architecture-and-Rules)

> **Purpose**: Defines the approved technology stack, folder map, coding standards, and mandatory **18-point security & operational hardening checklist** before Phase 2 implementation begins.

---

## 1. Approved Technology Stack

| Layer | Technology | Rationale |
|---|---|---|
| **Frontend** | Next.js 16 (App Router), React 19, TypeScript 5, Tailwind CSS 4, `lucide-react` | Server Components for fast `<3s` load, strict TypeScript, zero-bloat UI |
| **Backend API** | Java 21, Spring Boot 3.4 (Modular Monolith), Spring Security, `JdbcClient`, Flyway | Strong typing, transactional integrity, `FOR UPDATE SKIP LOCKED`, `pg_try_advisory_xact_lock`, native `SseEmitter` |
| **Database** | PostgreSQL 16/17 + Redis (or Bucket4j + Caffeine/Redis) | Relational ACID, `open_data` schema isolation, `append-only` audit trigger |
| **AI / ML (Phase 4)** | Python 3.12 FastAPI + `scikit-learn` / `LightGBM` (ONNX/Joblib) | Isolated microservice with 400ms circuit breaker & deterministic fallback |
| **File Storage** | S3-compatible private bucket (AWS S3 / Supabase Storage) | Pre-signed PUT/GET URLs (5-min TTL), MIME/magic-byte check, zero public bucket exposure |
| **Notifications** | Transactional Outbox (`notification_outbox`) + Resend/AWS SES + SMS adapter | Reliable retries with Dead-Letter Queue; never blocks HTTP request |
| **Deployment** | Docker Compose (local/staging) -> Vercel/CloudFront (Frontend) + Railway/Render/AWS ECS (Backend + Postgres) | Single parent domain or explicit CORS origin; HTTPS enforced |

---

## 2. Target Repository Folder Map

```text
Lokvanta/
├── docs/
│   ├── 1-PRD.md
│   ├── 2-Architecture-and-Rules.md
│   ├── 3-Phases-Plan.md
│   └── 4-Design-and-Memory.md
├── frontend/                     # Next.js 16 App Router
│   ├── src/
│   │   ├── app/                  # 7 interconnected routes + layout
│   │   ├── components/           # UI primitives, shells, forms, charts
│   │   └── lib/                  # api.ts (real API client), sse.ts, types.ts
│   └── .env.local.example        # Safe template (never committed with secrets)
├── backend/                      # Spring Boot 3.4 Modular Monolith
│   ├── src/main/java/com/lokvanta/
│   │   ├── auth/                 # Login, register, invite, MFA, rate-limit
│   │   ├── complaints/           # Registration, idempotency, SLA, workflow, SSE
│   │   ├── departments/          # Departments, categories, officer load balancing
│   │   ├── escalations/          # SweeperService (60s advisory lock)
│   │   ├── analytics/            # KPIs, CSV export, live external feeds
│   │   ├── portalbridge/         # Open311 + API Setu outbox
│   │   └── common/               # SecurityConfig, headers, exceptions, audit
│   ├── src/main/resources/
│   │   ├── db/migration/         # Flyway V1..Vn SQL migrations
│   │   └── application.yml       # Profile-driven config (prod debug=off)
│   └── docker-compose.yml        # Local Postgres + Redis
└── ml/                           # Phase 4 Python FastAPI + ETL
    ├── etl_load.py
    ├── train.py
    └── app.py
```

---

## 3. Mandatory 18-Point Security & Ops Checklist

Every single item below is a **non-negotiable release gate** enforced in Phases 2, 3, 5, and 6:

1. **API Keys for Security**: All external/internal service keys (Resend/SES, Open-Meteo/Socrata token, Bhashini, API Setu, ML internal service key `X-Internal-ML-Key`) are server-side only, never exposed in `NEXT_PUBLIC_*` env vars.
2. **ENV Management**: Separate `.env.example` templates; `.env`, `.env.local`, `*.pem`, `*.key` strictly in `.gitignore`. Startup fails fast if required prod secrets are missing.
3. **Login (No Dummy Login + Optional Twilio Verify OTP)**: `SEED_DEMO=false` and `NEXT_PUBLIC_SHOW_DEMO=false` in production. Real BCrypt(12) password hashing, account lockout after 5 failed attempts (15-min cooldown), email verification, single-use signed password reset tokens, and optional **Twilio Verify** SMS/WhatsApp OTP login for Citizens (rate-limited at 3 OTP requests/min per phone & IP; `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_VERIFY_SERVICE_SID` stored server-side only).
4. **Admin Security**: Admin accounts cannot self-register. Bootstrapped via one-time CLI/env seed only; `/api/v1/admin/**` requires `ROLE_ADMIN` + mandatory TOTP MFA in production.
5. **Own Data Isolation (IDOR Prevention)**: Citizens can only read/reply/rate their own complaints (`citizen_id == me.id()`). Accessing any other citizen's complaint returns `404 Not Found` (not `403`, preventing ID enumeration). Officers are scoped to assigned tickets (`officer_id == me.id()`), Supervisors to `department_id`.
6. **Forms & Input Validation**: Server-side Bean Validation (`@Valid`, length limits, enum allowlists) + frontend Zod schemas. Every complaint submission requires an `Idempotency-Key` header to prevent duplicate tickets on flaky networks.
7. **Updates & State Transitions**: Strict finite-state machine (`SUBMITTED -> ASSIGNED -> IN_PROGRESS -> AWAITING_INFORMATION -> RESOLUTION_PROPOSED -> RESOLVED / REOPENED`). Officers cannot self-close (`RESOLVED` requires citizen confirmation or 7-day auto-resolve). Append-only `audit_logs` PostgreSQL trigger blocks `UPDATE`/`DELETE`.
8. **Cleanup & Hygiene**: Scheduled cleanup of expired password-reset tokens, expired invite tokens, stale idempotency keys (>24h), and orphaned unattached upload intents.
9. **Files & Uploads**: Private object storage only (no serving raw uploads from local disk in prod). Pre-signed PUT/GET URLs (5-min TTL), strict MIME + magic-byte + extension allowlist (`jpg`, `png`, `webp`, `pdf`), max 5 MB/file, filename UUID sanitization (no path traversal).
10. **Database Security**: Parameterized queries only (`JdbcClient` named params — zero string concatenation). Least-privilege DB user, TLS (`sslmode=require` in prod), `open_data` schema strictly isolated from `public` PII tables.
11. **Password Policy**: Minimum 10 chars (uppercase, lowercase, digit, symbol), BCrypt cost 12, breached-password check, never logged or returned in DTOs.
12. **Git Hygiene**: `.gitignore` blocks `.env*`, `target/`, `node_modules/`, `*.joblib`, `*.csv.gz`, `data/raw/`. Pre-commit/CI secret scanning enabled; no secrets in commit history.
13. **XSS Protection**: React JSX auto-escaping enforced; zero `dangerouslySetInnerHTML`; user-uploaded filenames & remarks sanitized; strict Content-Security-Policy (`script-src 'self'`).
14. **Rate Limiting**: Bucket4j (backed by Redis in prod / Caffeine in single-node) on:
    - `/api/v1/auth/login`, `/register`, `/forgot-password`: 5 req/min per IP
    - `/api/v1/public/track/**`: 30 req/min per IP
    - `/api/v1/complaints` (POST): 10 req/min per user
    - `/api/v1/public/live-data/refresh`: Admin-only or 1 req/5 min
15. **Endpoints & RBAC**: Explicit allowlist in `SecurityFilterChain`; default-deny `.anyRequest().authenticated()`. Swagger/OpenAPI (`/swagger-ui/**`, `/v3/api-docs/**`) disabled in `prod` profile.
16. **CORS ("Course")**: Exact-origin allowlist (`CORS_ALLOWED_ORIGINS` env var) — never `*` with `allowCredentials(true)`. Only `GET, POST, PUT, PATCH, DELETE, OPTIONS` and explicit headers (`Authorization, Content-Type, X-XSRF-TOKEN, Idempotency-Key`).
17. **Security Headers**: Spring Security & Next.js enforce:
    - `Strict-Transport-Security: max-age=31536000; includeSubDomains`
    - `X-Content-Type-Options: nosniff`
    - `X-Frame-Options: DENY`
    - `Referrer-Policy: strict-origin-when-cross-origin`
    - `Permissions-Policy: camera=(), microphone=(self), geolocation=(self)`
    - `Content-Security-Policy`
18. **Debug Off in Prod**: `SPRING_PROFILES_ACTIVE=prod` disables stack traces (`server.error.include-stacktrace=never`), SQL logging (`spring.jpa.show-sql=false`), Actuator exposure (only `/actuator/health`), and Next.js source maps in production builds.

---

## 4. Coding & AI Agent Rules

- **No silent catches**: Log warnings on ML/external feed fallbacks and expose degraded status in `/actuator/health`.
- **Small files**: Keep Next.js page files `<= 120` lines by extracting step/table/chart components.
- **No `demo.ts` fallback**: If `NEXT_PUBLIC_API_BASE_URL` is missing, fail loudly with a clear configuration banner — never silently return empty arrays or fake echoes.
- **Honest data & realistic seed hygiene**: Every chart/table displays its exact source and freshness timestamp (`Live` vs `Historical up to <date>`). Never use placeholder names like `Test`, `Dummy`, or `Road_1` in reference/seed data—always use structured, domain-realistic records (e.g., `MG Road — Ward 111 — Last Inspection: Jan 2024`). Any Python `BeautifulSoup`/`Scrapy` ingestion must target public non-gated pages only, respect `robots.txt`, and never bypass CAPTCHAs or auth walls.
