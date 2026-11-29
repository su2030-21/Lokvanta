# Phase 1 — Project Plan & Workspace Setup

## Objective
Set up a clean, secure workspace for **Lokvanta**, lock the MVP scope (7 logical interconnected pages + BBMP dataset), and configure Git/environment hygiene before writing application code.

## Prerequisites
- **Git**, **JDK 21**, **Maven 3.9+**, **Node.js 20+**, **Python 3.12+**, **Docker Desktop**.
- Datasets already downloaded in `data/raw/` (`bbmp-citizen-grievances.csv.gz`, `bbmp_grievances_sample.csv`, `nyc_311_live.csv`, `cfpb_consumer_live.csv`, `india_open_meteo_live.csv`).

## Step-by-Step Guide
1. **Verify Tools**: Run version checks for Java, Node, Python, and Docker.
2. **Initialize Git & `.gitignore`**: Block `.env*`, `node_modules/`, `target/`, `*.joblib`, `data/raw/*.gz`.
3. **Create Per-App Env Templates**:
   - `backend/.env.example`: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `REDIS_URL`, `MAIL_API_KEY`, `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_VERIFY_SERVICE_SID`, `CORS_ALLOWED_ORIGINS`, `INTERNAL_ML_KEY`.
   - `frontend/.env.local.example`: `NEXT_PUBLIC_API_BASE_URL=http://localhost:8080`, `NEXT_PUBLIC_SHOW_DEMO=false` (never put Next.js env only at repo root).
4. **Confirm 7-Page Route Map** (9 routes paired into 7 logical pages):
   `/` -> `/track` -> `/login` & `/register` -> `/submit` -> `/citizen` -> `/staff` -> `/admin` & `/analytics`.
5. **Confirm GitHub Adaptation Rules**:
   - Borrow workflow ideas from `egovernments/Citizen-Complaint-Resolution-System` without copying Kafka/microservices.
   - Borrow 4-step form UX & Open311 contract from `mysociety/fixmystreet` without copying Perl/legacy code.
   - Use `Vonter/bbmp-citizen-grievances` strictly inside `open_data` schema (strip `Staff Name` PII).

## Exact Folder & File Structure
```text
Lokvanta/
├── .gitignore
├── backend/
│   └── .env.example
├── frontend/
│   └── .env.local.example
├── ml/
│   ├── collect_datasets.py    # Already created
│   ├── scrape_public_data.py  # Already created
│   └── requirements.txt       # Already created
├── data/
│   ├── DATASET_MANIFEST.md    # Already created
│   └── raw/                   # Already populated
└── docs/
    ├── 00-master-plan.md
    ├── phase-1-project-plan.md
    ├── phase-2-data-and-model-training.md
    ├── phase-3-backend-api.md
    ├── phase-4-frontend-ui.md
    └── phase-5-integration-testing-deployment.md
```

## Commands to Run
```powershell
# 1. Verify all runtimes are installed
java -version; node -v; python --version; docker --version

# 2. Initialize git if not already initialized
git init
```
- `java -version` / `node -v` / `python --version` / `docker --version`: Confirms your local environment is ready.
- `git init`: Starts version control so every phase can be committed cleanly.

## Code Requirements
- **Zero application code** in Phase 1.
- Never commit `.env`, `.env.local`, or API keys to Git.

## Acceptance Criteria
- [ ] All 4 runtimes respond without errors.
- [ ] `.gitignore` blocks secrets, build folders, and large archives.
- [ ] `backend/.env.example` and `frontend/.env.local.example` exist.
- [ ] `docs/00-master-plan.md` and `docs/phase-1-project-plan.md` are reviewed.

## Common Beginner Mistakes & How to Avoid Them
- **Mistake**: Putting `.env.example` only at the repo root (Next.js won't read it from root). **Fix**: Keep `frontend/.env.local.example` inside `frontend/`.
- **Mistake**: Copying an entire GitHub repo blindly (brings broken dependencies and unused services). **Fix**: Build only the needed MVP modules cleanly.
- **Mistake**: Committing `.env` with real passwords/API keys. **Fix**: Add `.env*` to `.gitignore` on Day 1.

## Phase 1 Checklist
- [ ] Runtimes verified (`java`, `node`, `python`, `docker`)
- [ ] `.gitignore`, `backend/.env.example`, and `frontend/.env.local.example` created
- [ ] Ready for Phase 2 (`docs/phase-2-data-and-model-training.md`)
