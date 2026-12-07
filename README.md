# Lokvanta — Digital Complaint & Grievance Management System

Centralized, real-time civic grievance registration, Honest SLA tracking, 3-level auto-escalation, and BBMP analytics platform.

## Live Links
- **Frontend (Vercel)**: https://lokvanta-five.vercel.app
- **GitHub Repository**: https://github.com/su2030-21/Lokvanta

## Architecture
- **Frontend (`frontend/`)**: Next.js 16 (App Router), TypeScript, Tailwind CSS (`Spruce #0F4C4C` / `Terracotta #B5502B`), 7 interconnected pages.
- **Backend (`backend/`)**: Java 21, Spring Boot 3.4 Modular Monolith, PostgreSQL 16/19 + Flyway (`V1__core_schema.sql`), Spring Security (BCrypt-12, CSRF, Bucket4j rate limits, security headers), `SseEmitter` (`/api/v1/events`), `SweeperService` (60s advisory lock), Open311 (`/api/open311/v2/services.json`).
- **AI / ML (`ml/`)**: Python FastAPI (`:8090`) serving `TF-IDF + Calibrated LinearSVC` (`model.joblib`, `0.9742` Test Macro-F1 on 1.23M BBMP records).

---

## Local Setup (Fresh Contributor Runbook)

Run all commands from the repository root (`Lokvanta/`) unless noted otherwise.

### 1. Create the PostgreSQL Database
**Option A — Docker Compose** (from `backend/`):
```powershell
cd backend
docker compose up -d
cd ..
```
**Option B — Local PostgreSQL (port `5432`)**:
```sql
CREATE USER lokvanta WITH PASSWORD 'lokvanta_dev_password';
CREATE DATABASE lokvanta OWNER lokvanta;
```
*(Flyway automatically applies `backend/src/main/resources/db/migration/V1__core_schema.sql` when the backend starts.)*

### 2. Start the Backend (`http://localhost:8081`)
```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"
```
Verify health: `curl http://localhost:8081/actuator/health` → `{"status":"UP"}`.

### 3. Download Datasets & Train the ML Service (Optional)
Run from the repository root (`Lokvanta/`):
```powershell
pip install -r ml/requirements.txt
python ml/collect_datasets.py
python ml/train.py
export INTERNAL_ML_KEY=<random string, 16+ chars>   # ML service refuses to start without it
uvicorn ml.app:app --port 8090
# Backend needs the SAME INTERNAL_ML_KEY (and ML_SERVICE_URL=http://localhost:8090), or suggestions silently come back empty.
```
- `ml/collect_datasets.py` downloads `bbmp-citizen-grievances.csv.gz` and live open feeds into `data/raw/`.
- `ml/train.py` trains the baseline classifier and exports `ml/model.joblib`.
- Verify health: `curl http://localhost:8090/health` → `{"ok":true,"modelLoaded":true}`.

### 4. Configure & Start the Frontend (`http://localhost:3000`)
Create `frontend/.env.local` (copy from `frontend/.env.local.example`) and set:
```env
NEXT_PUBLIC_API_BASE_URL=http://localhost:8081
NEXT_PUBLIC_USE_MOCK=false
```
Then install and start Next.js:
```powershell
cd frontend
npm install
npm run dev
```
Open **http://localhost:3000** in your browser.
