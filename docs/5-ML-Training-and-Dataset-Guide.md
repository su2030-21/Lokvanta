# Lokvanta — Model Training, Dataset Suitability & Step-by-Step Guide (Document 5)

> **Purpose**: Explains which GitHub/Open datasets are suitable for training **Lokvanta's** AI models, how to download them, and a step-by-step guide to train, evaluate, and serve the ML models + Voice + Multilingual pipeline.

---

## 1. Dataset Suitability Matrix (From Our 5 GitHub Reference Repos)

| Dataset / Repo | Rows & Format | Suitable for Training? | Exact Role in Lokvanta |
|---|---|---|---|
| **[Vonter/bbmp-citizen-grievances](https://github.com/Vonter/bbmp-citizen-grievances)** (`data/raw/bbmp-citizen-grievances.csv.gz`) | `1,230,890` rows, `12` cols (`28.8 MB`) | **YES — Primary Training Dataset** | Trains **Category/Subcategory Classifier** (`Electrical`, `Solid Waste`, `Road Maintenance`, etc.) and **SLA Breach Risk Predictor** (`zone`, `ward`, `mode`, `hour`). Drop `Staff Name` PII and 474 bad dates (`1900`–`2048`). |
| **Kaggle GoI Grievance Report** (`government-of-india-grievance-report`) | English + Hinglish citizen complaint text | **YES — Text Enrichment** | Supplements BBMP's short category labels with real citizen free-text descriptions for better NLP generalization. |
| **NYC 311 Live API** (`data/raw/nyc_311_live.csv`) | `1,000` live rows (Socrata JSON/CSV) | **Benchmark / Live Feed Only** | Used for `/analytics` live stream & Open311 schema validation (US city categories differ from Indian wards, so do not mix into Indian routing weights). |
| **CFPB Consumer API** (`data/raw/cfpb_consumer_live.csv`) | `500` live rows | **Consumer Domain Benchmark** | Used for `consumerhelpline.gov.in` (E-Consumer) analog analytics & testing consumer-complaint triage. |
| **Open-Meteo Live** (`data/raw/india_open_meteo_live.csv`) | `8` Indian cities live weather + AQI | **Context Feature Only** | Adds live rainfall/AQI risk badges next to drainage/flooding/garbage-burning complaints. |
| **FixMyStreet / DIGIT CCRS** (`mysociety/fixmystreet`, `egovernments/Citizen-Complaint-Resolution-System`) | Codebases (no bulk dataset) | **Architecture & Schema Reference** | Provides Open311 GeoReport v2 API contracts and Indian municipal PGR workflow/SLA state machine. |

---

## 2. Step-by-Step Guide: Downloading Datasets & Reference Models

### Step 1 — Download All Live & BBMP Datasets (Already Automated)
Run the collector script already created in `ml/collect_datasets.py`:
```powershell
python ml/collect_datasets.py
```
This downloads into `data/raw/`:
- `bbmp-citizen-grievances.csv.gz` (`28.8 MB`, `1,230,890` Indian civic rows)
- `bbmp_grievances_sample.csv` (`2,000` PII-stripped sample rows)
- `nyc_311_live.csv` (`1,000` live rows)
- `cfpb_consumer_live.csv` (`500` live rows)
- `india_open_meteo_live.csv` (`8` Indian cities)

### Step 2 — Optional: Download Kaggle & HuggingFace Models
- **Kaggle (Optional Text Enrichment)**:
  ```powershell
  pip install kaggle
  kaggle datasets download -d ayushyajnik/government-of-india-grievance-report -p data/raw --unzip
  ```
- **Pre-trained Indic NLP Model (`AI4Bharat/IndicBERT`)**:
  ```powershell
  pip install transformers torch sentence-transformers
  # HuggingFace automatically caches ai4bharat/IndicBERTv2-MLM-Sam-TLM on first load
  ```

---

## 3. Step-by-Step Guide: Training & Serving the Lokvanta AI Model

### Step 1 — Install ML Dependencies
```powershell
pip install pandas scikit-learn lightgbm joblib fastapi uvicorn psycopg[binary]
```

### Step 2 — Clean & Load into PostgreSQL (`ml/etl_load.py`)
1. Stream `data/raw/bbmp-citizen-grievances.csv.gz` in 50,000-row chunks.
2. Drop `Staff Name` (PII) and filter out `474` impossible dates (`< 2015` or `> 2026`).
3. Map top categories (`Electrical`, `Solid Waste (Garbage) Related`, `Road Maintenance(Engg)`, `Forest`, `veterinary`, `Health Dept`, `E khata / Khata services`, `Road Infrastructure`) to Lokvanta departments.
4. Load into the isolated `open_data.bbmp_grievances` table via `psycopg COPY`.

### Step 3 — Train Models with Temporal Validation (`ml/train.py`)
1. **Prevent Data Leakage**: Use `2020–2025` rows for training and `2026` rows for temporal validation.
2. **Model A — Fast Category Classifier**:
   - Features: `Category + Sub Category + Staff Remarks` (normalized text) + curated Indian civic phrases.
   - Algorithm: `TfidfVectorizer(ngram_range=(1, 2), max_features=50000)` + `LinearSVC` (calibrated with `CalibratedClassifierCV` for confidence scores).
   - Target Gate: **Macro-F1 `>= 0.85`** on top-8 categories.
3. **Model B — SLA Breach Risk Predictor**:
   - Features: `category`, `zone`, `ward`, `grievance_mode`, `submission_hour`, `active_queue_depth`.
   - Algorithm: `LightGBM` binary classifier predicting whether a ticket will breach SLA (`PR-AUC` logged).
4. **Model C — Duplicate Clustering**:
   - Multilingual embeddings (`sentence-transformers`) + same `ward` + `48h` time window (`cosine_similarity > 0.82`).
5. **Export**: Save `ml/model.joblib` (and optional ONNX artifacts) and run 4 sanity probes (`"Streetlight not working on MG Road"` -> `Electrical`, `"Garbage not collected"` -> `Solid Waste`, `"Deep pothole"` -> `Road Maintenance`, `"Stray dog menace"` -> `Veterinary`).

### Step 4 — Serve via FastAPI with 400ms Circuit Breaker (`ml/app.py`)
1. Start FastAPI on `:8090` requiring `X-Internal-ML-Key` header:
   - `POST /internal/ml/predict-complaint` -> returns `{ suggestedDepartment, priority, breachProbability, confidence, duplicateCandidates }`.
   - `GET /health` -> returns `{ ok: true, modelLoaded: true }`.
2. **Spring Boot Integration (Human-in-the-Loop)**:
   - Spring Boot calls `:8090` with a **400ms Resilience4j timeout**.
   - If `:8090` is down or `confidence < 0.75`, fall back to deterministic keyword rules and log a warning.
   - Citizens/Officers **confirm** the suggested category; AI never auto-routes or auto-closes without human/deterministic rules.

---

## 4. Multilingual & Voice Pipeline Setup (`bhashini-dibd/ulca` + `next-intl`)

1. **UI Chrome (`amannn/next-intl`)**: Place translated UI strings in `frontend/messages/<locale>.json` (`en`, `hi`, `kn`, `ta`, `te`, `mr`, `bn`, `ur`, etc.) with `dir="rtl"` for Urdu/Kashmiri/Sindhi.
2. **Dynamic Citizen Text (Bhashini NMT)**: Register at `bhashini.gov.in`, store `BHASHINI_USER_ID` and `BHASHINI_ULCA_API_KEY` in server `.env`, strip phone/email/Aadhaar via regex before calling `dhruva-api.bhashini.gov.in`, and cache translations in `translation_cache`.
3. **Voice Assistant**: Use browser `SpeechRecognition` (single recorder, `speakOut = false` by default, explicit error messages for `not-allowed`/`no-speech`/`network`), optionally backed by Bhashini ASR (`POST /api/v1/voice/transcribe`, rate-limited 10 req/min).
