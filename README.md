# Lokvanta — Digital Complaint & Grievance Management System

Centralized, real-time civic grievance registration, Honest SLA tracking, 3-level auto-escalation, and BBMP analytics platform.

## Live Links
- **Frontend (Vercel)**: https://lokvanta-five.vercel.app
- **GitHub Repository**: https://github.com/su2030-21/Lokvanta

## Architecture
- **Frontend (`frontend/`)**: Next.js 16 (App Router), TypeScript, Tailwind CSS (`Spruce #0F4C4C` / `Terracotta #B5502B`), 7 interconnected pages.
- **Backend (`backend/`)**: Java 21, Spring Boot 3.4 Modular Monolith, PostgreSQL 16/19 + Flyway, Spring Security (BCrypt-12, CSRF, Bucket4j rate limits, security headers), `SseEmitter` (`/api/v1/events`), `SweeperService` (60s advisory lock), Open311 (`/api/open311/v2/services.json`).
- **AI / ML (`ml/`)**: Python FastAPI (`:8091`) serving `TF-IDF + Calibrated LinearSVC` (`model.joblib`, `0.9742` Test Macro-F1 on 1.23M BBMP records).

## Local Runbook
1. **Backend**:
   ```powershell
   cd backend
   mvn spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"
   ```
2. **ML Service** (optional):
   ```powershell
   pip install -r ml/requirements.txt
   python ml/train.py
   uvicorn ml.app:app --port 8091
   ```
3. **Frontend**:
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
