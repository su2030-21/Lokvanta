# Phase 2 — Data Understanding & Baseline Model Training

## Objective
Understand the **1,230,890-row BBMP dataset**, generate a **data-quality report**, clean the data safely, and train a **simple, fast baseline ML model** (`TF-IDF + LinearSVC`) that suggests a complaint department—without overcomplicating with deep learning.

## Prerequisites
- Phase 1 complete; Python 3.12+ installed.
- `data/raw/bbmp-citizen-grievances.csv.gz` present in `data/raw/`.

## Step-by-Step Guide

### Milestone 1: Data Understanding & Quality Report (Do This First!)
1. **Install Python packages** (`pandas`, `scikit-learn`, `joblib`, `fastapi`, `uvicorn`).
2. **Inspect the dataset**: Load `data/raw/bbmp_grievances_sample.csv` (2,000 rows) first, then profile `bbmp-citizen-grievances.csv.gz`:
   - Check total rows, column names, missing values (`null` counts), and date range (`min`/`max`).
   - Check class balance across `Category` (note: top 4 categories cover ~81% of rows; `Rating` is 97% blank, so do **not** use `Rating` as a target).
3. **Save a Data-Quality Report** (`ml/data_quality_report.md`): Record row counts, dropped columns (`Staff Name` PII), and bad dates (`474` rows in `1900`–`2048`).

### Milestone 2: Cleaning, Splitting & Baseline Model
4. **Clean Data**:
   - Drop `Staff Name` (PII).
   - Drop rows with invalid dates (`< 2015` or `> 2026`).
   - Combine `Category + Sub Category + Staff Remarks` (or citizen-style phrases) as input text `X`, and map `Category` to Lokvanta's 8 departments as label `y`.
5. **Train / Validation / Test Split (Temporal Split — Prevents Data Leakage)**:
   - **Train set**: `2020–2024` complaints
   - **Validation set**: `2025` complaints (tune hyperparameters)
   - **Test set**: `2026` complaints (final unbiased score)
6. **Train Simple Baseline Model**:
   - Use `TfidfVectorizer(ngram_range=(1,2), max_features=50000)` + `LinearSVC` (wrapped in `CalibratedClassifierCV` for probability confidence).
   - *Why not deep learning?* A linear TF-IDF baseline trains in `< 30` seconds on CPU, is easy to debug, and already hits high accuracy on structured civic categories.
7. **Evaluate**: Print `classification_report` (**Macro-F1 >= 0.85** target on top 8 categories) and a confusion matrix.
8. **Save & Wrap in Prediction Function**:
   - Export `ml/model.joblib`.
   - Write `predict_category(text: str)` in `ml/app.py` (FastAPI `:8090`, protected by `X-Internal-ML-Key` header).

## Exact Folder & File Structure
```text
Lokvanta/
├── data/raw/
│   ├── bbmp-citizen-grievances.csv.gz
│   └── bbmp_grievances_sample.csv
└── ml/
    ├── requirements.txt
    ├── inspect_data.py          # Milestone 1: data quality report
    ├── data_quality_report.md   # Generated report
    ├── train.py                 # Milestone 2: clean, split, train, save
    ├── model.joblib             # Saved baseline model (gitignored)
    └── app.py                   # FastAPI :8090 prediction service
```

## Commands to Run
```powershell
# 1. Install ML dependencies
pip install pandas scikit-learn joblib fastapi uvicorn

# 2. Run Milestone 1 inspection
python ml/inspect_data.py

# 3. Train baseline model and save model.joblib
python ml/train.py

# 4. Start prediction API locally
uvicorn ml.app:app --port 8090
```
- `inspect_data.py`: Prints shape, nulls, date range, and top categories.
- `train.py`: Splits by year, fits TF-IDF + LinearSVC, logs Macro-F1, saves `model.joblib`.
- `uvicorn ml.app:app --port 8090`: Serves `POST /internal/ml/predict-complaint` and `GET /health`.

## Code Requirements
- Never train on `Staff Name` or future `2026` dates inside the `2020–2024` training split.
- Always return `{ "department": "...", "confidence": 0.0-1.0 }` so the backend can fall back if `confidence < 0.75`.

## Acceptance Criteria
- [ ] `ml/data_quality_report.md` documents exact row counts, nulls, and dropped bad dates.
- [ ] `ml/model.joblib` exists and passes 4/4 sanity probes (Electrical, Solid Waste, Roads, Veterinary).
- [ ] `GET http://localhost:8090/health` returns `{"ok": true, "modelLoaded": true}`.

## Common Beginner Mistakes & How to Avoid Them
- **Mistake**: Random train/test split on time-series data (causes data leakage). **Fix**: Split by year (`2020–2024` train, `2025` val, `2026` test).
- **Mistake**: Starting with BERT/GPU fine-tuning before testing a simple baseline. **Fix**: Always prove `TF-IDF + LinearSVC` first.

## Phase 2 Checklist
- [ ] Data-quality report generated
- [ ] Temporal split verified
- [ ] Baseline `model.joblib` trained (`Macro-F1 >= 0.85`)
- [ ] FastAPI `:8090` responding to `/health` and `/predict-complaint`
