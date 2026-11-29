# Lokvanta — Production-Ready Product Requirements Document (1-PRD)

> **Project Title**: **Lokvanta** — Digital Complaint & Grievance Management System (India Civic Edition — BBMP Dataset Powered)  
> **Collaborating Organization**: [Unified Mentor](https://www.unifiedmentor.com/)  
> **Reference Portals**: [Consumer Forum / E-Consumer Helpline](https://consumerhelpline.gov.in/) · CPGRAMS (`pgportal.gov.in`) · MeitY API Setu (`apisetu.gov.in`)  
> **Primary Indian Dataset**: `data/raw/bbmp-citizen-grievances.csv.gz` (`1,230,890` real Bengaluru municipal grievances across 8 Zones & 485 Wards, ODbL-1.0)  
> **Status**: Production-Ready PRD Baseline (Phase 1)

---

## 1. Context & Problem Statement

### Context
**Lokvanta** is a centralized, responsive web platform enabling Indian citizens and customers to register civic or consumer complaints, track their status in real time via Server-Sent Events (SSE), and verify resolution. Municipal/departmental authorities manage complaints efficiently through role-based dashboards, business-hours Service Level Agreement (SLA) escalation workflows, and analytics grounded in **1,230,890 real BBMP grievance records** + live environmental feeds.

### Problem Statement
Current grievance handling processes suffer from:
- **Manual complaint registration and tracking** across disconnected helplines, WhatsApp, and spreadsheets.
- **Lack of transparency for complainants** — no named officer, no live timeline, and no verifiable SLA due date.
- **No defined escalation mechanism** when departments breach SLAs.
- **Poor accountability and reporting** — officers can mark tickets closed without citizen verification.
- **Limited data insights** for leadership decision-making across categories, zones/wards, and departments.

---

## 2. Primary & Secondary Objectives

### Primary Objectives
1. Provide a **single digital platform** for complaint registration (`LKV-2026-DEPT-######`) and real-time tracking.
2. Enable **transparent, real-time status updates** (timeline view + SSE live push + email/SMS outbox).
3. Implement **structured multi-level escalation** (`Officer -> Supervisor (Level 1) -> Admin (Level 2)`).
4. Improve **resolution time and accountability** via citizen-verified closure (`Accept & Rate 1–5` or `Reopen`).

### Secondary Objectives
1. Enhance citizen/customer trust and satisfaction.
2. Reduce manual routing/triage workload for municipal departments.
3. Provide analytics for performance monitoring across BBMP zones, wards, and categories.
4. Support scalability across departments, regions, and national grievance portals.

---

## 3. User Personas

| Persona | Role | Primary Goal | Key Permissions |
|---|---|---|---|
| **1. Guest / Public Citizen** | Unauthenticated Visitor | Check complaint status by ID; inspect city/zone transparency metrics | Read `/`, `/track`, `/analytics` (non-PII only) |
| **2. Registered Citizen** | `CITIZEN` (Self-registered + DPDP consent) | File grievances, upload evidence, reply to clarifications, verify & rate closure | Own complaints only (`404` on others' IDs) |
| **3. Department Officer** | `OFFICER` (Admin-invited, dept-scoped) | Work assigned SLA queue, request clarification (pauses SLA), propose resolution with proof | Assigned tickets (`officer_id == me.id()`) |
| **4. Zone Supervisor** | `SUPERVISOR` (Admin-invited, dept-scoped) | Monitor officer workload, handle Level-1 SLA escalations, reassign tickets | Department-scoped queue & team load |
| **5. System Admin** | `ADMIN` (CLI-seeded + TOTP MFA) | Configure departments/SLAs, invite staff, resolve Level-2 escalations, export KPIs & audit logs | System-wide governance |

---

## 4. The 7 Interconnected Pages & Their Users

| # | Route | Page Name | Target Users | What Happens & How It Connects |
|---|---|---|---|---|
| **1** | `/` | **Public Landing & Transparency Hub** | Guest, Citizen | Explains how Lokvanta works, shows SLA table & live city metrics. Links to `/track`, `/submit`, `/analytics`, `/login`. |
| **2** | `/track` | **Real-Time Complaint Tracker** | Guest, Citizen | Search by `LKV-2026-DEPT-######` ID; displays status pill, named department, SLA due date, and live SSE timeline. Links to `/submit` & `/login`. |
| **3** | `/login` & `/register` | **Secure Auth & DPDP Consent** | All Users | Real email/password login (no dummy login), email verification, 5-fail lockout, Admin TOTP MFA. Redirects to `/citizen`, `/staff`, or `/admin`. |
| **4** | `/submit` | **4-Step Complaint Wizard** | Registered Citizen | Step 1 What happened (BBMP categories), Step 2 Where (Zone/Ward), Step 3 Files (pre-signed S3), Step 4 Review & Idempotent Submit -> redirects to `/citizen`. |
| **5** | `/citizen` | **Citizen Dashboard & Verification** | Registered Citizen | Lists own complaints with live SSE updates, clarification replies, and `Accept & Rate (1–5)` / `Not Fixed -> Reopen` modal -> links to `/track/[id]` & `/submit`. |
| **6** | `/staff` | **Officer & Supervisor Workspace** | Officer, Supervisor | SLA-sorted queue, `Start Work`, `Ask Citizen` (pauses SLA), `Propose Resolution`, plus Supervisor Level-1 escalations & officer reassignment. |
| **7** | `/admin` & `/analytics` | **Admin Governance & BBMP Analytics** | Admin (full), Public/Staff (read insights) | Department/SLA config, staff invites, Level-2 escalations, audit logs, CSV export, and **BBMP 1.23M-row + Live NYC 311 / Open-Meteo** analytics. |

---

## 5. Core User Flows (Step-by-Step)

1. **Registration & Verification Flow**: User lands on `/` -> clicks `Sign Up` (`/register`) -> enters name, email, phone, strong password (BCrypt-12) + accepts DPDP consent -> receives verification email -> verifies token -> reaches `/citizen` dashboard.
2. **Complaint Submission & Auto-Assignment Flow**: Citizen clicks `File a Complaint` (`/submit`) -> completes 4 steps (Category, Zone/Ward, Evidence upload, Review) -> submits with `Idempotency-Key` -> server assigns `LKV-2026-<DEPT>-<SEQ>`, computes business-hours SLA, and assigns least-loaded active officer via `FOR UPDATE SKIP LOCKED` -> Citizen redirected to `/citizen` & receives confirmation.
3. **Clarification Pause & Resolution Flow**: Officer opens `/staff` -> sets `IN_PROGRESS` -> if info is missing, clicks `Ask Citizen` (`AWAITING_INFORMATION`, pausing SLA clock) -> Citizen replies on `/citizen` (resuming SLA clock) -> Officer uploads proof and clicks `Propose Resolution` (`RESOLUTION_PROPOSED`) -> Citizen receives SSE/email alert -> Citizen clicks `Accept & Rate (1–5)` -> status becomes `RESOLVED`.
4. **Automated Escalation Flow**: `SweeperService` runs every 60s under `pg_try_advisory_xact_lock`: warns officer at 75% SLA -> escalates to **Supervisor (Level 1)** at 100% breach -> escalates to **Admin (Level 2)** 24h post-breach -> auto-resolves 7 quiet days after `RESOLUTION_PROPOSED`.

---

## 6. Feature List: MVP (v1) vs. Future Enhancements

### MVP (v1 — Production Core)
- 7 interconnected responsive pages (`375px`, `768px`, `1280px`).
- Real authentication (no dummy logins), RBAC, Admin TOTP MFA, Bucket4j rate limiting, and 18-point security hardening.
- 4-step complaint registration with S3 pre-signed uploads & idempotent submit.
- Honest business-hours SLA clock, clarification pause, and 3-level auto-escalation.
- Citizen-verified closure (`Accept & Rate 1–5` / `Reopen`).
- Real-time SSE updates (`/api/v1/events`) + email outbox notifications.
- Analytics & CSV export powered by **BBMP Indian dataset** (`open_data`) + **live Open-Meteo & NYC 311** feeds.
- Open311 GeoReport v2 adapter & Jurisdictional Handoff to CPGRAMS / NCH.

### Future Enhancements (Post-v1 / Phase 4+)
- **Mobile App Integration**: Native iOS/Android companion apps.
- **AI-Based Complaint Categorization**: Human-in-the-Loop FastAPI classifier, duplicate clusterer, and SLA breach risk predictor.
- **Multilingual Support**: All 22 Indian Scheduled Languages + English (`next-intl` + Bhashini NMT).
- **Voice-Assisted Complaint Registration**: Indic ASR speech-to-text draft filling with human confirmation.
- **National Grievance Portal Sync**: Live API Setu partner credentials for bi-directional CPGRAMS (`pgportal.gov.in`) and NCH (`1915`) sync.

---

## 7. Indian BBMP Dataset Alignment (`data/raw/bbmp-citizen-grievances.csv.gz`)

Profiling the downloaded **1,230,890-row** BBMP dataset (`Vonter/bbmp-citizen-grievances`, ODbL-1.0) directly shapes Lokvanta's Indian municipal schema:
- **Top Categories Mapped to Lokvanta Departments**:
  - `Electrical` (`429,277` rows) -> Streetlights & Electrical Dept
  - `Solid Waste (Garbage) Related` (`361,295` rows) -> Solid Waste Management (SWM)
  - `Road Maintenance(Engg)` (`175,522`) & `Road Infrastructure` (`20,174`) -> Roads & Infrastructure
  - `Forest` (`57,769`), `veterinary` (`51,953`), `Health Dept` (`42,281`), `E khata / Khata services` (`24,992`) -> Civic & Revenue Services
- **8 BBMP Zones**: `East` (`205,686`), `South` (`203,421`), `Mahadevapura` (`188,384`), `Bommanahalli` (`170,358`), `RRNagar` (`156,564`), `West` (`138,897`), `Yelahanka` (`121,095`), `Dasarahalli` (`39,423`).
- **Intake Channels Observed**: `Sahaaya Helpline` (`417,255`), `Nammabengaluru App` (`412,540`), `BBMP-UDP` (`155,067`), `Whatsapp` (`85,034`), `BSWML Control Room` (`47,772`).
- **Honesty & Hygiene Rules**: Drop `Staff Name` PII, filter 474 invalid dates (`1900`–`2048`), store in isolated `open_data` schema, and label charts *"BBMP Historical Benchmark (1.23M rows, up to 21 Aug 2026)"* alongside live Open-Meteo / NYC 311 streams.

---

## 8. Edge Cases & Error Handling

| Edge Case | System Behavior |
|---|---|
| **Invalid password / Brute force** | Generic `"Invalid credentials"` error; locks account for 15 min after 5 failed attempts; logs event to `audit_logs`. |
| **Empty search results (`/track` or `/analytics`)** | Clear empty-state card with actionable next step (e.g., check ID format `LKV-2026-DEPT-######` or reset filters). |
| **Duplicate submit (flaky network)** | `Idempotency-Key` header returns the original `201/200` ticket without creating a duplicate row. |
| **Invalid / malicious file upload** | Pre-signed S3 upload rejects files `> 5 MB` or mismatched MIME/magic bytes (e.g. `.exe` renamed to `.jpg`) with `400 Bad Request`. |
| **Cross-citizen ID probing (IDOR)** | `GET /api/v1/complaints/{otherId}` returns `404 Not Found` (never `403`, preventing ID enumeration). |
| **Rate limit exceeded** | Bucket4j returns `429 Too Many Requests` with `Retry-After` header. |
| **Clarification SLA fairness** | Setting `AWAITING_INFORMATION` pauses the SLA clock; citizen reply adds elapsed paused business hours back to `sla_due_at`. |
| **External API / ML timeout** | 400ms–3s timeout falls back gracefully to cached/deterministic behavior and marks `/actuator/health` degraded. |

---

## 9. Tech Stack, Core Entities, KPIs, Assumptions & Deliverables

- **Stack**: Next.js 16 (React 19, TypeScript 5, Tailwind 4) + Spring Boot 3.4 (Java 21, `JdbcClient`, Flyway, `SseEmitter`) + PostgreSQL 16 + Redis + Python FastAPI (Phase 4).
- **Core Entities**: `users`, `departments`, `categories`, `complaints`, `complaint_events`, `attachments`, `notifications`, `notification_outbox`, `portal_bridge_outbox`, `audit_logs`, `open_data.*`.
- **KPIs**: Avg Resolution Time (`< 48` business hrs), % Resolved Within SLA (`>= 85%`), Escalation Rate (`< 15%`), User Satisfaction Score (`>= 4.2/5`), Complaints Closed per Department.
- **Assumptions & Constraints**: Browser/internet access; departments follow SLA policies; DPDP Act 2023 & GIGW 3.0 compliance; 18-point security checklist; `< 3s` p95 response time.
- **Deliverables & Impact**: 4 planning docs, 7-page responsive web app, role-based dashboards, automated tests, live cloud deployment — delivering faster, transparent, data-driven civic grievance resolution.
