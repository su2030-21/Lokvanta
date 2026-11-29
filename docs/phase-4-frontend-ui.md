# Phase 4 — Frontend UI (UI/UX Pro Max + Tailwind CSS & shadcn/ui)

## Objective
Build a clean, fast, accessible **7-page Next.js 16 frontend** using **Tailwind CSS + shadcn/ui** and **UI/UX Pro Max** ("Data-Dense Dashboard" + Civic Trust), so you never have to design components from scratch.

## Prerequisites
- Phase 3 backend running on `http://localhost:8080`.
- Node.js 20+ installed.

## Simple, Modern UI Plan (No Design-From-Scratch Needed)
- **Component Library**: **shadcn/ui** (`Button`, `Card`, `Badge`, `Table`, `Input`, `Select`, `Tabs`, `Dialog`, `Skeleton`, `Alert`) on top of **Tailwind CSS 4** + `lucide-react` icons.
- **Colors (Frozen Design Lock)**:
  - Canvas: `#FAF9F6` (warm off-white) · Surface Cards: `#FFFFFF` with `1px solid #E5E7EB`
  - Primary Brand (**Spruce**): `#0F4C4C` (nav, headings, secondary buttons, focus rings)
  - Primary Action (**Terracotta**): `#B5502B` fill (`#FFFFFF` text) — **maximum 1 per screen**; `#A8481F` for text links
  - Text: `#111827` (primary), `#4B5563` (muted, `>= 4.5:1` contrast)
  - **Forbidden**: Zero gradients, zero drop shadows, zero emojis in UI chrome, zero floating chatbots over forms.
- **Typography**: `Plus Jakarta Sans` (headings), `Inter` (body), `JetBrains Mono` (Ticket IDs, timestamps, SLA countdowns).
- **Spacing**: `4px` base grid (`p-4`/`p-6` cards, `gap-4`/`gap-6` layouts, `44px` minimum button/input height).

## Page-by-Page Wireframe Description (7 Interconnected Pages)

1. **`/` — Public Landing & Transparency Hub**:
   - *Top Bar*: Logo + `Track`, `How it works`, `Analytics`, `Sign in`, and 1 Terracotta `File a complaint` button.
   - *Body*: Centered hero ("Track every complaint to a named owner and a due date") -> 3-column "How it moves" strip -> SLA Due-Date Table -> Live City Metrics Strip.
2. **`/track` — Real-Time Complaint Tracker**:
   - Centered `LKV-2026-DEPT-######` search input -> Status Card (`Badge`, Department, SLA Due Date) -> Vertical Chronological Timeline (auto-updates via `EventSource`).
3. **`/login` & `/register` — Auth, Twilio OTP & DPDP Consent**:
   - Centered `420px` `Card` with `Tabs`: **Email & Password** | **Phone OTP (Twilio)**. Register tab includes mandatory DPDP consent checkbox. Zero dummy login buttons.
4. **`/submit` — 4-Step Complaint Wizard (FixMyStreet Pattern)**:
   - Clean stepper (`<= 120` lines per step): **1. What happened** (BBMP Category, Title, Description + collapsed `<details>` for optional Voice/AI suggestion) -> **2. Where** (BBMP Zone/Ward) -> **3. Files** (S3 upload) -> **4. Review & Submit** (`Idempotency-Key` + autosave).
5. **`/citizen` — Citizen Dashboard & Verification**:
   - Header (`My complaints`, `Help`, Bell, Account Menu) -> Filterable Complaint `Table` (cards on mobile) -> Inline Clarification Reply -> `Dialog` for **`Accept & Rate (1–5)` / `Reopen`**.
6. **`/staff` — Officer & Supervisor Workspace**:
   - Left Sidebar + Top Bar -> SLA-sorted Queue `Table` (`LKV-ID`, Category, Ward, Priority, Live Countdown) -> Slide-over Action `Dialog` (`Start Work`, `Ask Citizen` [pauses SLA], `Propose Resolution`). Supervisors get a **Team Load & Level-1 Escalation** tab.
7. **`/admin` & `/analytics` — Admin Governance & BBMP Analytics**:
   - 4-card KPI Strip (`tabular-nums`) -> `Tabs` for **Live Open-Meteo**, **Live NYC 311**, and **BBMP Historical Benchmark (1.23M rows, up to 21 Aug 2026)** -> Admin Tabs (Departments/SLAs, Staff Invites, Level-2 Escalations, Audit Logs) + **Export CSV** button.

## Responsive, Empty, Loading & Error States
- **Responsive**: `375px` (tables collapse to stacked cards; mobile nav drawer), `768px` (2-col grid), `1280px` (full sidebar + table).
- **Loading**: `shadcn/ui` `Skeleton` rows matching exact table/card height (no layout shift).
- **Empty State**: Bordered box with clear message + 1 action button (e.g., *"No complaints found. File your first complaint."*).
- **Error State**: `Alert` banner with retry action; **zero `demo.ts` silent fallback** if backend URL is missing.

## Exact Folder & File Structure
```text
frontend/
├── .env.local               # NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
├── src/app/
│   ├── page.tsx             # Page 1: /
│   ├── track/page.tsx       # Page 2: /track
│   ├── login/page.tsx       # Page 3: /login & /register
│   ├── submit/page.tsx      # Page 4: /submit
│   ├── citizen/page.tsx     # Page 5: /citizen
│   ├── staff/page.tsx       # Page 6: /staff
│   └── analytics/page.tsx   # Page 7: /admin & /analytics
├── src/components/          # ui/ (shadcn), shells/, wizard/, charts/
└── src/lib/                 # api.ts (strict real API), sse.ts, types.ts
```

## Commands to Run
```powershell
npx create-next-app@latest frontend --typescript --tailwind --app
cd frontend
npx shadcn@latest init
npm run dev
```
- `create-next-app` + `shadcn init`: Scaffolds Next.js, Tailwind, and accessible UI primitives.
- `npm run dev`: Starts frontend on `http://localhost:3000`.

## Acceptance Criteria
- [ ] All 7 pages render cleanly at `375px`, `768px`, and `1280px` with zero horizontal scroll.
- [ ] Every page has loading, empty, and error states.
- [ ] `npm run build` succeeds with zero TypeScript errors.

## Common Beginner Mistakes & How to Avoid Them
- **Mistake**: Putting all 4 wizard steps + AI + voice in one huge 500-line file. **Fix**: Split into 4 small step components (`<= 120` lines each).
- **Mistake**: Returning fake demo data when API fails. **Fix**: Show a clear `Alert` banner so bugs are never hidden.

## Phase 4 Checklist
- [ ] Tailwind + shadcn/ui + Spruce/Terracotta tokens configured
- [ ] All 7 interconnected pages built and linked
- [ ] Live SSE updates working without page reload
- [ ] `npm run build` passes
