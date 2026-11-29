# Lokvanta — 5 GitHub Reference Repos, Architecture Upgrades & 6-Phase Prompt Plan

> **Purpose**: Maps 5 verified open-source GitHub repositories to exact **Frontend**, **Backend**, **AI/ML**, **Voice Assistant**, and **Multilingual** upgrades for **Lokvanta**, followed by a **6-Phase Prompt Plan** and **Step-by-Step Implementation Guide**.

---

## 1. Five Recommended GitHub Repositories & Exact Changes for Lokvanta

| # | GitHub Repository | What It Provides | Frontend Changes for Lokvanta | Backend Changes for Lokvanta |
|---|---|---|---|---|
| **1** | **[egovernments/Citizen-Complaint-Resolution-System](https://github.com/egovernments/Citizen-Complaint-Resolution-System)** *(DIGIT CCRS)* | Production Indian municipal grievance lifecycle (filing, routing, SLA, resolution) | Replace heavy legacy React micro-frontends with **Next.js 16 App Router + Tailwind 4** (`Spruce #0F4C4C` / `Terracotta #B5502B`), 7 interconnected pages, and `SseEmitter` live updates (zero reload needed). | Replace heavy multi-service Kafka/MDMS stack with a **Spring Boot 3.4 Modular Monolith**, `JdbcClient`, Flyway, `FOR UPDATE SKIP LOCKED` officer load-balancing, and 60s `SweeperService` SLA escalation. |
| **2** | **[Vonter/bbmp-citizen-grievances](https://github.com/Vonter/bbmp-citizen-grievances)** | 1,230,890 real BBMP Sahaaya 2.0 grievances across 8 Zones & 485 Wards | Power `/analytics` with real BBMP zone/category charts labeled *"Historical Benchmark (up to 21 Aug 2026)"* alongside live Open-Meteo & NYC 311 feeds. | Load into isolated `open_data` PostgreSQL schema (strip `Staff Name` PII, drop 474 bad dates), and seed Lokvanta's `departments` & `categories` from the top 8 BBMP categories. |
| **3** | **[mysociety/fixmystreet](https://github.com/mysociety/fixmystreet)** | Proven civic issue reporting UX + Open311 interoperability | Adopt its clean **4-step wizard** (`/submit`: What happened -> Where -> Files -> Review) with collapsed optional helpers (`<details>`) so mobile (`375px`) stays uncluttered. | Add **Open311 GeoReport v2** endpoints (`/api/open311/v2/services.json`, `/requests.json`) + **API Setu / CPGRAMS / NCH** outbox & Jurisdictional Handoff. |
| **4** | **[AI4Bharat/IndicBERT](https://github.com/AI4Bharat/IndicBERT)** | Pre-trained & fine-tuned Indic NLP models (`IndicBERTv2`) for Indian languages & Hinglish | Show AI category/priority chip as **collapsed/optional suggestion** inside Step 1 of `/submit` — never auto-submitting without citizen confirmation. | Wrap **TF-IDF + LinearSVC** (`model.joblib`), **LightGBM SLA Breach Predictor**, and optional **IndicBERT** in a Python FastAPI `:8090` service with `X-Internal-ML-Key` and a **400ms Resilience4j circuit breaker**. |
| **5** | **[bhashini-dibd/ulca](https://github.com/bhashini-dibd/ulca)** + **[amannn/next-intl](https://github.com/amannn/next-intl)** | MeitY Bhashini ULCA/Dhruva (22 Scheduled Languages NMT/ASR/TTS) + Next.js App Router i18n | Use `next-intl` static JSON bundles (`messages/<locale>.json`) for UI chrome, header/account language switcher, `dir="rtl"` for `ur`/`ks`/`sd`, and single-recorder **Voice Input** (`SpeechRecognition` with explicit error messages). | Add `V2__multilang.sql` (`translation_cache`, `source_language`), server-only `BhashiniClient` (API keys in env, regex PII stripping before NMT/ASR, Redis 24h pipeline cache), and original-text preservation. |

---

## 2. Deep-Dive: AI Model, Voice Assistant & Multilingual Upgrades

### A. AI / ML Model (Human-in-the-Loop, Phase 4)
1. **Data Isolation**: Train only on `open_data.bbmp_grievances` (temporal split: `2020–2025` train, `2026` validate) + Kaggle GoI Grievance dataset.
2. **Models**:
   - **Auto-Routing Classifier**: Fast baseline `TF-IDF + LinearSVC` (`>= 0.85` macro-F1 on top-8 BBMP categories) or fine-tuned `AI4Bharat/IndicBERT`.
   - **Duplicate Clusterer**: Multilingual sentence embeddings + same ward + 48h window (`cosine > 0.82`).
   - **SLA Breach Predictor**: LightGBM binary classifier (`category`, `ward`, `mode`, `hour`, `queue_depth`) flagging risk before 75% SLA.
3. **Safety Rule**: Spring Boot calls FastAPI `:8090` with a **400ms timeout**; if ML is down or confidence `< 0.75`, fall back silently to deterministic keyword rules and log a warning.

### B. Voice Assistant (Fixes ResolveSetu Bugs A4, A5, A6)
1. **Single Recorder Only**: Never start `MediaRecorder` + `SpeechRecognition` simultaneously on one mic. Use browser `SpeechRecognition` by default (hide mic button if unsupported).
2. **Visible Error Handling**: Handle `sr.onerror` (`not-allowed`, `no-speech`, `network`, `audio-capture`) with clear user-facing messages.
3. **Human Sign-Off**: Put transcript into the input box (`speakOut = false` by default). Never auto-submit a complaint by voice; optional Bhashini Dhruva ASR (`POST /api/v1/voice/transcribe`, rate-limited 10 req/min) fills the draft for citizen review.

### C. Multilingual Platform (22 Scheduled Languages + English)
1. **Two-Layer Separation**:
   - **UI Chrome** (buttons, nav, 10 statuses, DPDP notice): Static `next-intl` JSON (`messages/<locale>.json`), human-reviewed.
   - **Citizen Complaint Text**: Dynamic translation via MeitY **Bhashini Dhruva NMT** (`POST /services/inference/pipeline`, `taskType: "nmt"`), cached in `translation_cache`.
2. **Record-of-Truth & Privacy**: Store the citizen's original text untouched; strip phone/email/Aadhaar via regex before calling Bhashini; show officers *"Auto-translated via Bhashini"* with a toggle to view original text.

---

## 3. Six-Phase Prompt Plan (Copy-Paste Sequentially)

| Phase | Goal | Exact Prompt to Use |
|---|---|---|
| **Phase 1 — Planning** | Read-only analysis & 4 docs | *(Completed)* — `1-PRD.md`, `2-Architecture-and-Rules.md`, `3-Phases-Plan.md`, `4-Design-and-Memory.md`, `Lokvanta-PRD.pdf`, and `data/raw/`. |
| **Phase 2 — Backend & DB** | Core Spring Boot + Postgres | *"Phase 2 – Backend and database: Implement the approved architecture in `docs/2-Architecture-and-Rules.md` and `docs/3-Phases-Plan.md` (Tasks 2.1–2.6). Create `backend/` with Docker Compose (Postgres 16 + Redis), Flyway `V1__core_schema.sql` (including BBMP departments/zones and `open_data` schema), `ComplaintService` (Idempotency-Key, `FOR UPDATE SKIP LOCKED`, Honest SLA pause), `SweeperService` (60s advisory lock), `SseEmitter` (`/api/v1/events`), `AnalyticsService` (KPIs + CSV + live NYC 311/Open-Meteo), `PortalBridgeService` (Open311 + API Setu outbox), and `OutboxWorker`. Verify `mvn -q compile` and Flyway startup."* |
| **Phase 3 — Security** | 18-point hardening | *"Phase 3 – Security: Implement Tasks 3.1–3.5 from `docs/3-Phases-Plan.md` and all 18 rules in `docs/2-Architecture-and-Rules.md`: real BCrypt(12) auth (zero dummy logins, `SEED_DEMO=false` in prod), 5-fail lockout, email verify & password reset, Admin TOTP MFA, IDOR `404` checks, Bucket4j rate limits (`429`), S3 pre-signed URLs + MIME/magic-byte validation, exact-origin CORS, CSP/HSTS/X-Frame-Options/nosniff headers, scheduled token cleanup, and debug/Swagger off in `prod`. Verify with unit/MockMvc security tests."* |
| **Phase 4 — AI / ML** | ETL, training & FastAPI | *"Phase 4 – AI/ML: Implement Tasks 4.1–4.3 from `docs/3-Phases-Plan.md`. Build `ml/etl_load.py` to load `data/raw/bbmp-citizen-grievances.csv.gz` into `open_data`, `ml/train.py` (2020–2025 train, 2026 validate, export `model.joblib` with `>= 0.85` macro-F1), and `ml/app.py` (FastAPI `:8090` with `X-Internal-ML-Key`), wired to Spring Boot via a 400ms circuit breaker."* |
| **Phase 5 — Frontend** | 7 pages + UI/UX Pro Max | *"Phase 5 – Frontend and integration: Implement Tasks 5.1–5.5 from `docs/3-Phases-Plan.md` following `docs/4-Design-and-Memory.md` (Spruce `#0F4C4C`, Terracotta `#B5502B`, zero gradients/shadows/emojis, zero `demo.ts`). Build all 7 interconnected pages (`/`, `/track`, `/login` & `/register`, `/submit`, `/citizen`, `/staff`, `/admin` & `/analytics`) with `EventSource` SSE live updates, collapsed optional AI/voice helpers, and `next-intl` i18n scaffolding. Verify `npm run build`."* |
| **Phase 6 — Testing & Deploy** | E2E, audit & live deploy | *"Phase 6 – Testing and deployment: Implement Tasks 6.1–6.3 from `docs/3-Phases-Plan.md`. Run Testcontainers Postgres integration tests (`mvn test`), Playwright E2E + `375/768/1280px` responsive & Lighthouse accessibility checks (`>= 90`), verify `< 3s` p95 response, set prod flags (`SEED_DEMO=false`, `SPRING_PROFILES_ACTIVE=prod`), and deploy to live HTTPS URLs."* |

---

## 4. Step-by-Step Implementation Guide (Runbook)

1. **Prerequisites**: Install **JDK 21**, **Maven 3.9+**, **Node.js 20+**, **Python 3.12+**, and **Docker Desktop**.
2. **Start Infrastructure (Phase 2)**: `cd backend && docker compose up -d` (starts PostgreSQL 16 + Redis), then `mvn spring-boot:run` to apply Flyway `V1`.
3. **Harden Security (Phase 3)**: Configure `.env` (never commit), set `CORS_ALLOWED_ORIGINS`, `MAIL_API_KEY`, S3 keys, and verify `429` rate limits + `404` IDOR protection.
4. **Load Data & Train ML (Phase 4)**:
   - `pip install -r ml/requirements.txt`
   - `python ml/etl_load.py` (loads `data/raw/bbmp-citizen-grievances.csv.gz` into `open_data`)
   - `python ml/train.py` (writes `ml/model.joblib`)
   - `uvicorn ml.app:app --port 8090`
5. **Run Frontend (Phase 5)**: Create `frontend/.env.local` with `NEXT_PUBLIC_API_BASE_URL=http://localhost:8080` and `NEXT_PUBLIC_SHOW_DEMO=false`, then `npm install && npm run dev`.
6. **Verify & Deploy (Phase 6)**: Run `mvn test` + Playwright E2E, verify `< 3s` load on `/analytics`, deploy Frontend (Vercel/CloudFront) + Backend/DB (Railway/Render/AWS ECS + RDS), and smoke-test the live HTTPS URL.
