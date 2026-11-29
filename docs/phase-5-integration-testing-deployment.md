# Phase 5 — Integration, Testing & Deployment

## Objective
Verify the entire **Lokvanta** system end-to-end (ML + Backend + Frontend), run automated security/UI/performance tests (`< 3s` load), and deploy a live HTTPS production build.

## Prerequisites
- Phases 1–4 complete and passing locally.
- Cloud accounts ready: **Vercel** (Frontend) + **Railway / Render / AWS** (Backend + PostgreSQL + Redis + FastAPI) + **Resend/SES** + **S3/Supabase Storage**.

## Step-by-Step Guide
1. **End-to-End Integration Check**:
   - Start Postgres + Redis (`docker compose up -d`), ML FastAPI (`uvicorn ml.app:app --port 8090`), Spring Boot (`mvn spring-boot:run`), and Next.js (`npm run dev`).
   - Walk through the full flow: Register Citizen -> Submit Complaint (`LKV-...`) -> Officer `Ask Citizen` (SLA paused) -> Citizen Reply -> Officer `Propose Resolution` -> Citizen `Accept & Rate 5/5` -> Verify SSE live update & email outbox.
2. **Backend Automated Tests (`mvn test`)**:
   - Testcontainers PostgreSQL suite verifying: Login 5-fail lockout, Bucket4j `429` rate limit, Citizen IDOR `404`, `Idempotency-Key` duplicate guard, SLA pause math, and `SweeperService` Level-1/Level-2 escalation.
3. **Frontend E2E & Accessibility (`Playwright` + Lighthouse)**:
   - Run Playwright across `375px`, `768px`, and `1280px` viewports.
   - Verify keyboard-only navigation (`Tab`/`Enter`/`Escape`), `>= 4.5:1` contrast, and `< 3s` response on `/analytics`.
4. **Production Security Flip**:
   - Set `SPRING_PROFILES_ACTIVE=prod`, `SEED_DEMO=false`, `NEXT_PUBLIC_SHOW_DEMO=false`, `COOKIE_SECURE=true`.
   - Confirm Swagger (`/swagger-ui.html`) and stack traces are disabled in `prod`.
5. **Deploy & Smoke Test**:
   - Deploy PostgreSQL + Redis + Spring Boot + ML service; run Flyway migrations & `etl_load.py`.
   - Deploy Next.js to Vercel with `NEXT_PUBLIC_API_BASE_URL` pointing to your HTTPS API domain.
   - Smoke-test all 7 pages on the live HTTPS URL.

## Exact Folder & File Structure
```text
Lokvanta/
├── backend/src/test/java/com/lokvanta/   # Testcontainers integration tests
├── frontend/e2e/                         # Playwright E2E specs
└── deploy/                               # Dockerfiles & prod env checklist
```

## Commands to Run
```powershell
# 1. Backend integration tests
cd backend; mvn test

# 2. Frontend production build & Playwright E2E
cd frontend; npm run build; npx playwright test
```
- `mvn test`: Runs all JUnit 5 + Testcontainers security and workflow tests.
- `npm run build` / `npx playwright test`: Verifies production bundle and end-to-end browser flows.

## Code Requirements
- Zero hardcoded `localhost` URLs in production builds; all origins and keys read from environment variables.
- All external datasets on `/analytics` display their source and freshness timestamp.

## Acceptance Criteria
- [ ] `mvn test` passes 100%.
- [ ] `npx playwright test` passes across mobile (`375px`) and desktop (`1280px`).
- [ ] Lighthouse Accessibility `>= 90` and `/analytics` loads in `< 3 seconds`.
- [ ] Live HTTPS URL is accessible and all 7 pages work end-to-end.

## Common Beginner Mistakes & How to Avoid Them
- **Mistake**: Deploying with `SEED_DEMO=true` or `CORS *`. **Fix**: Use the production env checklist (`SEED_DEMO=false`, exact HTTPS origin).
- **Mistake**: Forgetting to set `NEXT_PUBLIC_API_BASE_URL` in Vercel before building. **Fix**: Set env vars in Vercel dashboard *before* triggering production build.

## Phase 5 Checklist
- [ ] `mvn test` green
- [ ] Playwright + Lighthouse checks green
- [ ] Production flags verified (`SEED_DEMO=false`, debug off)
- [ ] Live HTTPS URL smoke-tested across all 7 pages
