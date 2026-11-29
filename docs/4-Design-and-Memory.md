# Lokvanta — User Interface Document & Design Contract (4-User-Interface-Design)

> **Design System**: UI/UX Pro Max ("Data-Dense Dashboard" + Civic Trust) + **Ponytail** (smallest clean UI change, zero bloat)  
> **Quality Gate**: `agency-ui-finish-gate-reviewer` Design Contract  
> **Reference Inspiration**: `mysociety/fixmystreet` (4-step civic reporting), GOV.UK Design System, Linear, Zendesk, Stripe Dashboard

---

## 1. Design Contract (Pre-Implementation Finish Gate)

- **User + Job**:
  - *Citizens*: File a grievance in `< 2` minutes, track its named owner & SLA due date in real time, and verify resolution.
  - *Officers / Supervisors / Admins*: Triage SLA-ordered queues, pause SLA cleanly on clarification, resolve escalations, and export KPIs.
- **First-Read Object**:
  - On `/track` & `/citizen`: **Status Pill + Named Department/Owner + SLA Due Date**.
  - On `/staff`: **SLA Countdown & Priority Queue Table**.
  - On `/analytics`: **KPI Summary Strip + Live vs Historical Freshness Badge**.
- **Primary Action**: Exactly **one** Terracotta (`#B5502B`) primary CTA per screen.
- **Density Decision**: Balanced-to-compact **Data-Dense Dashboard** for `/staff`, `/admin`, `/analytics`; calm step-by-step wizard for `/submit`.
- **Forbidden Defaults**: NO gradients, NO drop shadows, NO glassmorphism, NO emojis in UI chrome, NO floating chatbot covering forms/footers, NO `demo.ts` silent fallbacks.

---

## 2. Frozen Design Tokens & Typography

| Token | Value | Usage |
|---|---|---|
| `--color-primary` (Spruce) | `#0F4C4C` | Brand header, active nav, secondary actions, focus rings |
| `--color-accent-fill` (Terracotta) | `#B5502B` | **One** primary CTA fill per screen (`#FFFFFF` text) |
| `--color-accent-text` (Terracotta Text) | `#A8481F` | AA-contrast (`>= 4.5:1`) accent text & links |
| `--color-bg` | `#FAF9F6` / `#FFFFFF` | Warm off-white canvas + `#FFFFFF` panels (`1px solid #E5E7EB`) |
| `--color-text` | `#111827` / `#4B5563` | Primary ink / Muted ink (`>= 4.5:1` contrast) |
| **Fonts** | `Plus Jakarta Sans` (Headings), `Inter` (Body), `JetBrains Mono` (Ticket IDs, SLA) | Loaded via `next/font/google` |

---

## 3. Page-by-Page UI Specification: The 7 Interconnected Pages

### Page 1: `/` — Public Landing & Live Transparency Hub
- **Users**: Guest, Citizen.
- **Layout (Ponytail)**: Public Header (`Track`, `How it works`, `Analytics`, `Sign in`, and 1 Terracotta `File a complaint` CTA; language selector in footer) -> Hero ("Track every complaint to a named owner and a due date") -> 3-step "How a complaint moves" -> SLA Due-Date Table -> Live City Metrics Strip.
- **Links to**: `/track`, `/submit`, `/analytics`, `/login`.

### Page 2: `/track` — Real-Time Complaint Tracker
- **Users**: Guest, Citizen.
- **Layout**: Centered `LKV-2026-DEPT-######` search bar -> Status Header Card (Status Pill, Named Department, SLA Due Date, Escalation Level) -> Chronological Public Timeline (live SSE `EventSource` updates).
- **Edge State**: Empty/invalid ID shows clear format hint without leaking whether another citizen owns an ID.

### Page 3: `/login` & `/register` — Secure Auth, Twilio OTP & DPDP Consent
- **Users**: All Roles (Guest -> Authenticated).
- **Layout**: Tabbed **Email + Password** and **Phone OTP (Twilio Verify)** for Citizens; Officer/Supervisor/Admin use **Email + Password + TOTP MFA**. Registration includes mandatory **DPDP Act 2023** consent checkbox. Zero dummy login buttons.
- **Redirects**: Role-based redirect to `/citizen`, `/staff`, or `/admin`.

### Page 4: `/submit` — 4-Step Complaint Wizard (FixMyStreet-Inspired)
- **Users**: Registered Citizen.
- **Layout**: Progress stepper (`<= 120` lines per step component):
  1. **Step 1 — What happened**: BBMP Category/Subcategory, Title, Description. Optional **Voice Input** (single `SpeechRecognition`) & **AI Category Suggestion** collapsed inside `<details>`.
  2. **Step 2 — Where**: BBMP Zone (`East`, `South`, `Mahadevapura`, etc.), Ward, Landmark/Address. Optional Ward Hint collapsed inside `<details>`.
  3. **Step 3 — Evidence Files**: Drag-and-drop pre-signed S3 upload (`jpg`, `png`, `webp`, `pdf` <= 5 MB).
  4. **Step 4 — Review & Submit**: Summary table + single Terracotta `Submit Complaint` button with `Idempotency-Key` & local draft autosave.

### Page 5: `/citizen` — Citizen Dashboard & Verification
- **Users**: Registered Citizen.
- **Layout**: Citizen Header (`My complaints`, `Help`, Notification Bell, Account Menu with Profile/Language/Sign out) -> Filterable complaint list with live SSE badges -> Inline Clarification Reply box -> **`Accept & Rate (1–5)` / `Not Fixed (Reopen)`** modal.

### Page 6: `/staff` — Officer & Supervisor Operations Workspace
- **Users**: Officer, Supervisor.
- **Layout**: Left Sidebar + Top Bar (Name + Sign out) -> SLA-sorted Queue Table (`LKV-ID`, Category, Zone/Ward, Priority, Live SLA Countdown) -> Action Drawer (`Start Work`, `Ask Citizen` [pauses SLA], `Propose Resolution` + proof upload). Supervisors see a **Team Load & Level-1 Escalation** tab for reassignment.

### Page 7: `/admin` & `/analytics` — Admin Governance & BBMP Real-Time Analytics
- **Users**: Admin (full governance + analytics), Public/Staff (read-only `/analytics`).
- **Layout**:
  - **KPI Strip** (`tabular-nums`): Avg Resolution Time, % Within SLA, Escalation Rate, Satisfaction Score, Closed per Dept.
  - **Dataset Tabs** (with honest freshness badges): *Live Open-Meteo (8 Indian Cities)*, *Live NYC 311 Stream*, *BBMP Historical Benchmark (1.23M rows, up to 21 Aug 2026)*.
  - **Admin Tabs**: Departments & SLA Policies, Staff Invites (SHA-256 72h tokens), Level-2 Escalations, Append-Only Audit Logs, and **CSV Export**.

---

## 4. Responsive & Accessibility Rules (WCAG 2.1 AA / GIGW 3.0)

- **Breakpoints**: `375px` (mobile: tables convert to key-value cards, 44px touch targets), `768px` (tablet), `1280px` (desktop).
- **Keyboard & Screen Reader**: Full `Tab`/`Enter`/`Escape` flow, `2px solid #0F4C4C` focus ring, `aria-live="polite"` for SSE status updates.
- **Project Memory**: `2026-11-29` — Added Twilio Verify OTP tab on `/login`, FixMyStreet 4-step pattern on `/submit`, and full 7-page UI spec.
